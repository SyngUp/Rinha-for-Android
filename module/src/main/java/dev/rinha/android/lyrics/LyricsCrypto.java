package dev.rinha.android.lyrics;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pure-Java codec for Apple Music Android offline lyrics files
 * ({@code /data/data/com.apple.android.music/no_backup/assets/<adamId>_lyrics.txt}).
 *
 * <p>Reverse-engineered from Apple Music 7.0.3 ({@code D8/f.c} &amp; {@code x8/a}):
 * <ul>
 *   <li>Key string = lowercase 64-char hex of {@code SHA-256(String.valueOf(dsid))}.</li>
 *   <li>AES-128 key = first 16 UTF-8/ASCII bytes of that hex string (not hex-decoded bytes).</li>
 *   <li>File content = {@code Base64.NO_WRAP(iv[16] || AES-128-CBC-PKCS5(plaintextUtf8)) + "\n"}.</li>
 * </ul>
 */
public final class LyricsCrypto {
    private static final String CIPHER_TRANSFORMATION = "AES/CBC/PKCS5Padding";
    private static final char[] HEX_LOWER = "0123456789abcdef".toCharArray();
    private static final ConcurrentHashMap<String, byte[]> DERIVED_KEY_CACHE = new ConcurrentHashMap<>();
    private static final Pattern ACCOUNT_OBJECT_PATTERN = Pattern.compile("\\{[^{}]*\"dsid\"[^{}]*\\}");
    private static final Pattern DSID_FIELD_PATTERN = Pattern.compile("\"dsid\"\\s*:\\s*\"?(\\d+)\"?");
    private static final Pattern ACTIVE_TRUE_PATTERN = Pattern.compile("\"active\"\\s*:\\s*true\\b");

    private LyricsCrypto() {}

    /**
     * Derives the 16-byte AES-128 key from an Apple Music account DSID.
     */
    public static byte[] deriveAesKey(String dsid) throws GeneralSecurityException {
        if (dsid == null) {
            throw new IllegalArgumentException("dsid must not be empty");
        }
        String trimmed = dsid.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("dsid must not be empty");
        }
        byte[] cached = DERIVED_KEY_CACHE.get(trimmed);
        if (cached != null) {
            return cached.clone();
        }
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(trimmed.getBytes(StandardCharsets.UTF_8));
        // Only the first 8 digest bytes produce the first 16 ASCII lowercase hex bytes.
        byte[] key = new byte[16];
        for (int i = 0; i < 8; i++) {
            int v = digest[i] & 0xFF;
            key[i * 2] = (byte) HEX_LOWER[v >>> 4];
            key[i * 2 + 1] = (byte) HEX_LOWER[v & 0x0F];
        }
        DERIVED_KEY_CACHE.put(trimmed, key);
        return key.clone();
    }

    /**
     * Decrypts a Base64-encoded offline {@code *_lyrics.txt} payload using the given account DSID.
     */
    public static String decryptOfflineLyrics(String base64Payload, String dsid) throws GeneralSecurityException {
        if (base64Payload == null) {
            throw new IllegalArgumentException("base64Payload is null");
        }
        String cleaned = stripWhitespace(base64Payload);
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("base64Payload is empty");
        }
        byte[] raw = Base64.getDecoder().decode(cleaned);
        if (raw.length <= 16) {
            throw new GeneralSecurityException("Offline lyrics payload too short (" + raw.length + " bytes)");
        }
        byte[] keyBytes = deriveAesKey(dsid);

        Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new IvParameterSpec(raw, 0, 16));
        byte[] plaintext = cipher.doFinal(raw, 16, raw.length - 16);
        return new String(plaintext, StandardCharsets.UTF_8);
    }

    /**
     * Tries multiple candidate DSIDs in order and returns the first decrypted payload that looks
     * like valid JSON or XML/TTML. Returns {@code null} if decryption fails for all candidates.
     */
    public static String decryptOfflineLyrics(String base64Payload, List<String> candidateDsids) {
        if (base64Payload == null || base64Payload.trim().isEmpty()
            || candidateDsids == null || candidateDsids.isEmpty()) {
            return null;
        }
        for (String dsid : candidateDsids) {
            if (dsid == null || dsid.trim().isEmpty() || "0".equals(dsid.trim())) {
                continue;
            }
            try {
                String decrypted = decryptOfflineLyrics(base64Payload, dsid);
                String trimmed = decrypted.trim();
                if (trimmed.startsWith("{") || trimmed.startsWith("<")) {
                    return decrypted;
                }
            } catch (Exception ignored) {
                // Try next candidate DSID.
            }
        }
        return null;
    }

    /**
     * Encrypts a UTF-8 plaintext payload into Apple Music's offline {@code *_lyrics.txt} format.
     * Primarily used for self-tests and round-trip verification.
     */
    public static String encryptOfflineLyrics(String plaintext, String dsid) throws GeneralSecurityException {
        byte[] keyBytes = deriveAesKey(dsid);
        byte[] iv = new byte[16];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new IvParameterSpec(iv));
        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        byte[] combined = new byte[iv.length + ciphertext.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
        return Base64.getEncoder().encodeToString(combined);
    }

    /**
     * Extracts raw TTML XML from a decrypted Apple Music offline lyrics payload.
     * Supports both JSON envelope ({@code attributes.ttmlLocalizations} / {@code attributes.ttml})
     * and direct raw TTML XML.
     */
    public static String extractTtmlFromPayload(String decryptedPayload) {
        if (decryptedPayload == null) {
            return "";
        }
        String trimmed = decryptedPayload.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.startsWith("<")) {
            return trimmed;
        }
        String localized = extractJsonStringField(trimmed, "ttmlLocalizations");
        if (localized != null && !localized.trim().isEmpty()) {
            return localized.trim();
        }
        String plainTtml = extractJsonStringField(trimmed, "ttml");
        if (plainTtml != null && !plainTtml.trim().isEmpty()) {
            return plainTtml.trim();
        }
        return "";
    }

    /**
     * Extracts candidate non-zero DSIDs from Apple Music's {@code AccountTable.json},
     * placing the active account's DSID first.
     */
    public static List<String> parseAccountTableDsids(String accountTableJson) {
        if (accountTableJson == null || accountTableJson.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> active = new ArrayList<>();
        List<String> others = new ArrayList<>();
        Matcher objMatcher = ACCOUNT_OBJECT_PATTERN.matcher(accountTableJson);
        while (objMatcher.find()) {
            String block = objMatcher.group();
            Matcher dsidMatcher = DSID_FIELD_PATTERN.matcher(block);
            if (!dsidMatcher.find()) {
                continue;
            }
            String dsid = dsidMatcher.group(1).trim();
            if (dsid.isEmpty() || "0".equals(dsid)) {
                continue;
            }
            if (ACTIVE_TRUE_PATTERN.matcher(block).find()) {
                active.add(dsid);
            } else {
                others.add(dsid);
            }
        }
        // Fallback if account object had nested braces (e.g. accountFlagsJson object)
        if (active.isEmpty() && others.isEmpty()) {
            Matcher fallback = DSID_FIELD_PATTERN.matcher(accountTableJson);
            while (fallback.find()) {
                String dsid = fallback.group(1).trim();
                if (!dsid.isEmpty() && !"0".equals(dsid)) {
                    others.add(dsid);
                }
            }
        }
        Set<String> ordered = new LinkedHashSet<>();
        ordered.addAll(active);
        ordered.addAll(others);
        return new ArrayList<>(ordered);
    }

    /**
     * Dependency-free RFC 8259 JSON string property extractor that properly handles escapes
     * (quotes, backslashes, control chars, and 4-hex-digit Unicode escapes).
     */
    public static String extractJsonStringField(String json, String fieldName) {
        if (json == null || fieldName == null || fieldName.isEmpty()) {
            return null;
        }
        String keyToken = "\"" + fieldName + "\"";
        int len = json.length();
        int searchFrom = 0;
        while (searchFrom < len) {
            int keyIdx = json.indexOf(keyToken, searchFrom);
            if (keyIdx < 0) {
                return null;
            }
            int pos = keyIdx + keyToken.length();
            while (pos < len && isJsonWhitespace(json.charAt(pos))) {
                pos++;
            }
            if (pos >= len || json.charAt(pos) != ':') {
                searchFrom = keyIdx + keyToken.length();
                continue;
            }
            pos++;
            while (pos < len && isJsonWhitespace(json.charAt(pos))) {
                pos++;
            }
            if (pos >= len || json.charAt(pos) != '"') {
                searchFrom = pos;
                continue;
            }
            pos++; // skip opening quote
            StringBuilder out = new StringBuilder();
            while (pos < len) {
                char c = json.charAt(pos++);
                if (c == '"') {
                    return out.toString();
                }
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (pos >= len) {
                    return null;
                }
                char esc = json.charAt(pos++);
                switch (esc) {
                    case '"':
                        out.append('"');
                        break;
                    case '\\':
                        out.append('\\');
                        break;
                    case '/':
                        out.append('/');
                        break;
                    case 'b':
                        out.append('\b');
                        break;
                    case 'f':
                        out.append('\f');
                        break;
                    case 'n':
                        out.append('\n');
                        break;
                    case 'r':
                        out.append('\r');
                        break;
                    case 't':
                        out.append('\t');
                        break;
                    case 'u':
                        if (pos + 4 <= len) {
                            String hex = json.substring(pos, pos + 4);
                            try {
                                out.append((char) Integer.parseInt(hex, 16));
                                pos += 4;
                            } catch (NumberFormatException ignored) {
                                out.append("\\u");
                            }
                        }
                        break;
                    default:
                        out.append(esc);
                        break;
                }
            }
            return null;
        }
        return null;
    }

    private static boolean isJsonWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    private static String stripWhitespace(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
