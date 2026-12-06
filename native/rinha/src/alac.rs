//! ALAC end-tag repair for decrypted Apple Music samples.
//!
//! Some Apple Music ALAC packets are missing the 3-bit end tag (`ID_END`, 0b111) after their
//! last element, which strict decoders report as errors. Only fully present, uncompressed
//! mono/stereo elements are repaired; compressed payloads and incomplete PCM are never
//! guessed or synthesized.
//!
//! Ported from the `am-alac` crate of am-hook. The repair is length-preserving, so box sizes,
//! `trun`/`stsz` sizes and chunk offsets stay valid.

use crate::bmff::{audio_sample_entry_head, spans};

/// The parts of the ALAC magic cookie needed to locate the end of a packet.
#[derive(Clone, Copy, Debug)]
pub struct AlacConfig {
    pub channels: usize,
    pub bits: u8,
    pub max_block: u32,
}

impl AlacConfig {
    /// Parses the 24-byte ALAC magic cookie (the payload of the `alac` box after its
    /// 4 version/flags bytes).
    pub fn from_cookie(cookie: &[u8]) -> Option<Self> {
        if cookie.len() != 24 || cookie[4] != 0 {
            return None;
        }
        let config = Self {
            max_block: u32::from_be_bytes(cookie[..4].try_into().ok()?),
            bits: cookie[5],
            channels: cookie[9] as usize,
        };
        config.valid().then_some(config)
    }

    /// Reads the cookie from an audio sample entry (`alac` after decryption).
    /// `entry` is the entry's payload after its box header.
    pub fn from_sample_entry(entry: &[u8]) -> Option<Self> {
        let head = audio_sample_entry_head(entry);
        if entry.len() < head {
            return None;
        }
        let cookie = spans(entry, head, entry.len()).ok()?.into_iter().find(|b| &b.kind == b"alac")?;
        let payload = &entry[cookie.payload()];
        // version/flags (4) + cookie (24)
        if payload.len() != 28 {
            return None;
        }
        Self::from_cookie(&payload[4..])
    }

    fn valid(self) -> bool {
        (1..=2).contains(&self.channels)
            && matches!(self.bits, 16 | 20 | 24 | 32)
            && (1..=65535).contains(&self.max_block)
    }

    /// Bit position right after the last element, if the packet is a single complete
    /// uncompressed element (a few padding bits at most may follow).
    fn end_bit(self, packet: &[u8]) -> Option<usize> {
        if !self.valid() || packet.len() < 3 {
            return None;
        }
        let header = u32::from_be_bytes([0, packet[0], packet[1], packet[2]]);
        if !matches!((header >> 21, self.channels), (0 | 3, 1) | (1, 2))
            || (header >> 5) & 0xfff != 0
            || (header >> 2) & 3 != 0
            || (header >> 1) & 1 != 1
        {
            return None;
        }
        let partial = (header >> 4) & 1 != 0;
        let samples = if partial {
            if packet.len() < 7 {
                return None;
            }
            (u32::from_be_bytes(packet[2..6].try_into().ok()?) << 7) | (packet[6] >> 1) as u32
        } else {
            self.max_block
        };
        if samples == 0 || samples > self.max_block {
            return None;
        }
        let end = 23 + if partial { 32 } else { 0 } + samples as usize * self.channels * self.bits as usize;
        let remaining = packet.len().checked_mul(8)?.checked_sub(end)?;
        (remaining <= 10).then_some(end)
    }

    /// Length-preserving repair of one MP4 sample. If the three bits do not fit in the
    /// existing packet it is left untouched: changing its size would break the sample
    /// table. Returns true only when a tag was actually written.
    pub fn repair_in_place(self, packet: &mut [u8]) -> bool {
        let Some(end) = self.end_bit(packet) else {
            return false;
        };
        if end + 3 > packet.len() * 8 || has_end(packet, end) {
            return false;
        }
        write_end(packet, end);
        true
    }
}

fn has_end(packet: &[u8], end: usize) -> bool {
    (end..end + 3).all(|i| packet[i / 8] & (0x80 >> (i % 8)) != 0)
}

fn write_end(packet: &mut [u8], end: usize) {
    for i in end..end + 3 {
        packet[i / 8] |= 0x80 >> (i % 8);
    }
    for i in end + 3..packet.len() * 8 {
        packet[i / 8] &= !(0x80 >> (i % 8));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn in_place_preserves_size_pcm_and_healthy_packets() {
        let config = AlacConfig { channels: 2, bits: 16, max_block: 1 };
        // 23 header bits + 32 PCM bits + 3 end bits + 6 padding bits.
        let broken = [0x20, 0, 2, 0x12, 0x34, 0x56, 0x78, 0];
        let mut packet = broken;
        assert!(config.repair_in_place(&mut packet));
        assert_eq!(&packet[..6], &broken[..6]);
        assert_eq!(packet[6] & 0xfe, broken[6] & 0xfe);
        assert_eq!(&packet[6..], &[0x79, 0xc0]);
        assert!(!config.repair_in_place(&mut packet));
        packet[7] |= 1; // Healthy tags leave even nonzero padding unchanged.
        let healthy = packet;
        assert!(!config.repair_in_place(&mut packet));
        assert_eq!(packet, healthy);
        let mut short = broken[..7].to_vec();
        assert!(!config.repair_in_place(&mut short));
        assert_eq!(short, broken[..7]);
        assert!(!config.repair_in_place(&mut broken[..6].to_vec()));
        let mut extra = broken.to_vec();
        extra.push(0);
        assert!(!config.repair_in_place(&mut extra));
    }

    #[test]
    fn reads_cookie_from_sample_entry() {
        let cookie = [0, 0, 0x10, 0, 0, 16, 40, 10, 14, 2, 0, 255, 0, 0, 0x40, 4, 0, 0x15, 0x88, 0x80, 0, 0, 0xac, 0x44];
        let mut entry = vec![0u8; 28];
        let mut payload = vec![0, 0, 0, 0];
        payload.extend_from_slice(&cookie);
        entry.extend_from_slice(&((payload.len() + 8) as u32).to_be_bytes());
        entry.extend_from_slice(b"alac");
        entry.extend_from_slice(&payload);
        let config = AlacConfig::from_sample_entry(&entry).unwrap();
        assert_eq!((config.channels, config.bits, config.max_block), (2, 16, 4096));
        // Not ALAC: no cookie box.
        assert!(AlacConfig::from_sample_entry(&entry[..28]).is_none());
        // A cookie of the wrong length is rejected.
        entry[28 + 3] -= 1;
        entry.pop();
        assert!(AlacConfig::from_sample_entry(&entry).is_none());
    }
}
