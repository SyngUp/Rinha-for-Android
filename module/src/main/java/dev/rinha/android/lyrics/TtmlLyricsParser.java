package dev.rinha.android.lyrics;

import dev.rinha.android.i18n.RinhaI18n;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.model.LyricsEmbedMode;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Pure-Java parser for Apple Music TTML (and AMLL TTML dialect) and converter to LRC / Enhanced LRC.
 *
 * <p>Modeled closely after {@code am-hook/web/lyrics/ttml.mjs} and {@code lrc.mjs}:
 * <ul>
 *   <li>Line-synced LRC: {@code [mm:ss.xx]line}</li>
 *   <li>Syllable / word-synced Enhanced LRC: {@code [mm:ss.xx]<mm:ss.xx>word1 <mm:ss.xx>word2<end>}</li>
 *   <li>Optional pronunciation (transliteration) and translation lines with matching timestamps</li>
 *   <li>Automatic spatial audio offset via {@code <audio lyricOffset="..." role="spatial"/>}</li>
 *   <li>Clean handling of background vocals ({@code ttm:role="x-bg"}) and replacement translations</li>
 * </ul>
 */
public final class TtmlLyricsParser {
    private static final String NS_APPLE = "http://music.apple.com/lyric-ttml-internal";
    private static final String NS_META = "http://www.w3.org/ns/ttml#metadata";
    private static final String NS_XML = "http://www.w3.org/XML/1998/namespace";
    private static final Pattern PAREN_GROUP = Pattern.compile("\\(+([^)]+)\\)+");
    private static final ThreadLocal<DocumentBuilder> DOC_BUILDER_CACHE = new ThreadLocal<>();

    public static final class WordToken {
        public final long beginMs;
        public final long endMs;
        public final String text;
        public final boolean spaceAfter;

        public WordToken(long beginMs, long endMs, String text, boolean spaceAfter) {
            this.beginMs = beginMs;
            this.endMs = endMs;
            this.text = text == null ? "" : text;
            this.spaceAfter = spaceAfter;
        }
    }

    public static final class LyricLine {
        public final String key;
        public final long beginMs;
        public final long endMs;
        public final String text;
        public final List<WordToken> tokens;
        public final String translation;
        public final String pronunciation;
        public final List<WordToken> pronunciationTokens;
        public final String bgText;
        public final List<WordToken> bgTokens;
        public final String bgTranslation;
        public final String bgPronunciation;
        public final List<WordToken> bgPronunciationTokens;

        public LyricLine(
            String key,
            long beginMs,
            long endMs,
            String text,
            List<WordToken> tokens,
            String translation,
            String pronunciation,
            List<WordToken> pronunciationTokens,
            String bgText,
            List<WordToken> bgTokens,
            String bgTranslation,
            String bgPronunciation,
            List<WordToken> bgPronunciationTokens
        ) {
            this.key = key == null ? "" : key;
            this.beginMs = beginMs;
            this.endMs = endMs;
            this.text = text == null ? "" : text;
            this.tokens = Collections.unmodifiableList(tokens);
            this.translation = translation == null ? "" : translation;
            this.pronunciation = pronunciation == null ? "" : pronunciation;
            this.pronunciationTokens = Collections.unmodifiableList(pronunciationTokens);
            this.bgText = bgText == null ? "" : bgText;
            this.bgTokens = Collections.unmodifiableList(bgTokens);
            this.bgTranslation = bgTranslation == null ? "" : bgTranslation;
            this.bgPronunciation = bgPronunciation == null ? "" : bgPronunciation;
            this.bgPronunciationTokens = Collections.unmodifiableList(bgPronunciationTokens);
        }
    }

    public static final class TtmlDocument {
        public final String timing; // "Word", "Line", "None"
        public final String language;
        public final long spatialOffsetMs;
        public final String translationLanguage;
        public final String translationType;
        public final boolean hasTranslation;
        public final String pronunciationLanguage;
        public final boolean hasPronunciation;
        public final List<String> songwriters;
        public final List<LyricLine> lines;

        public TtmlDocument(
            String timing,
            String language,
            long spatialOffsetMs,
            String translationLanguage,
            String translationType,
            boolean hasTranslation,
            String pronunciationLanguage,
            boolean hasPronunciation,
            List<String> songwriters,
            List<LyricLine> lines
        ) {
            this.timing = timing == null || timing.isEmpty() ? "None" : timing;
            this.language = language == null ? "" : language;
            this.spatialOffsetMs = spatialOffsetMs;
            this.translationLanguage = translationLanguage == null ? "" : translationLanguage;
            this.translationType = translationType == null ? "" : translationType;
            this.hasTranslation = hasTranslation;
            this.pronunciationLanguage = pronunciationLanguage == null ? "" : pronunciationLanguage;
            this.hasPronunciation = hasPronunciation;
            this.songwriters = Collections.unmodifiableList(songwriters);
            this.lines = Collections.unmodifiableList(lines);
        }

        public String describe() {
            String timingLabel;
            if ("Word".equalsIgnoreCase(timing)) {
                timingLabel = RinhaStrings.lyricsTimingWord();
            } else if ("Line".equalsIgnoreCase(timing)) {
                timingLabel = RinhaStrings.lyricsTimingLine();
            } else {
                timingLabel = RinhaStrings.lyricsTimingPlain();
            }
            StringBuilder sb = new StringBuilder(timingLabel);
            if (hasTranslation) {
                sb.append(RinhaStrings.lyricsHasTranslation());
            }
            if (hasPronunciation) {
                sb.append(RinhaStrings.lyricsHasPronunciation());
            }
            if (!lines.isEmpty()) {
                sb.append(" · ").append(RinhaI18n.countLines(lines.size()));
            }
            return sb.toString();
        }
    }

    public static final class LrcOptions {
        public final boolean syllable;
        public final boolean translation;
        public final boolean pronunciation;
        public final boolean spatial;

        public LrcOptions(boolean syllable, boolean translation, boolean pronunciation, boolean spatial) {
            this.syllable = syllable;
            this.translation = translation;
            this.pronunciation = pronunciation;
            this.spatial = spatial;
        }
    }

    private static final class LocalizationBlock {
        final String language;
        final String type;
        final Map<String, Element> entries;

        LocalizationBlock(String language, String type, Map<String, Element> entries) {
            this.language = language == null ? "" : language;
            this.type = type == null ? "" : type;
            this.entries = entries;
        }
    }

    private static final class VoiceData {
        String text;
        List<WordToken> tokens;
        String translation;
        String pronunciation;
        List<WordToken> pronunciationTokens;
    }

    private TtmlLyricsParser() {}

    /**
     * Parses a TTML timestamp such as {@code "27.395"}, {@code "1:23.456"}, or {@code "0:01:23.456"}
     * into milliseconds.
     */
    public static long parseTimeMs(String raw) {
        if (raw == null) {
            return 0L;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return 0L;
        }
        String[] parts = trimmed.split(":");
        if (parts.length > 3) {
            return 0L;
        }
        double totalSeconds = 0.0;
        for (String part : parts) {
            try {
                totalSeconds = totalSeconds * 60.0 + Double.parseDouble(part.trim());
            } catch (NumberFormatException error) {
                return 0L;
            }
        }
        return Math.round(totalSeconds * 1000.0);
    }

    /**
     * Formats milliseconds as {@code mm:ss.xx} (centiseconds), matching {@code am-hook/web/lyrics/lrc.mjs}.
     */
    public static String formatStamp(long ms) {
        long cs = Math.max(0L, ms / 10L);
        long minutes = cs / 6000L;
        int seconds = (int) ((cs / 100L) % 60L);
        int centis = (int) (cs % 100L);
        StringBuilder sb = new StringBuilder(10);
        if (minutes < 10L) {
            sb.append('0').append(minutes);
        } else {
            sb.append(minutes);
        }
        sb.append(':')
            .append((char) ('0' + (seconds / 10)))
            .append((char) ('0' + (seconds % 10)))
            .append('.')
            .append((char) ('0' + (centis / 10)))
            .append((char) ('0' + (centis % 10)));
        return sb.toString();
    }

    private static DocumentBuilder acquireDocumentBuilder() throws Exception {
        DocumentBuilder builder = DOC_BUILDER_CACHE.get();
        if (builder != null) {
            builder.reset();
            return builder;
        }
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Throwable ignored) {
            // Android's Expat/XmlPull DOM builder may not recognize Xerces-specific features.
        }
        builder = factory.newDocumentBuilder();
        DOC_BUILDER_CACHE.set(builder);
        return builder;
    }

    public static TtmlDocument parse(String xml) throws Exception {
        if (xml == null || xml.trim().isEmpty()) {
            throw new IllegalArgumentException("TTML XML is empty");
        }
        DocumentBuilder builder = acquireDocumentBuilder();
        Document doc = builder.parse(new InputSource(new StringReader(xml)));
        Element root = doc.getDocumentElement();
        if (root == null || !"tt".equals(localName(root))) {
            throw new IllegalArgumentException("Invalid TTML root element");
        }

        Element body = firstChild(root, "body");
        if (body == null) {
            throw new IllegalArgumentException("TTML missing <body>");
        }

        Element head = firstChild(root, "head");
        Element metadata = firstChild(head, "metadata");
        Element itunesMeta = firstChild(metadata, "iTunesMetadata");

        String timing = attrNS(root, NS_APPLE, "timing", "None");
        String language = attrNS(root, NS_XML, "lang", "");

        long spatialOffsetMs = 0L;
        for (Element audio : childElements(itunesMeta, "audio")) {
            String role = audio.getAttribute("role");
            String offsetStr = audio.getAttribute("lyricOffset");
            if ("spatial".equals(role) && offsetStr != null && !offsetStr.trim().isEmpty()) {
                try {
                    double sec = Double.parseDouble(offsetStr.trim());
                    if (Double.isFinite(sec)) {
                        spatialOffsetMs = Math.round(sec * 1000.0);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        LocalizationBlock translationBlock = readLocalization(itunesMeta, "translations", "translation");
        LocalizationBlock pronunciationBlock = readLocalization(itunesMeta, "transliterations", "transliteration");

        List<String> songwriters = new ArrayList<>();
        Element swParent = firstChild(itunesMeta, "songwriters");
        for (Element sw : childElements(swParent, "songwriter")) {
            String name = cleanText(sw);
            if (!name.isEmpty()) {
                songwriters.add(name);
            }
        }

        List<Element> divs = childElements(body, "div");
        List<LyricLine> lines = new ArrayList<>();
        boolean anyTranslation = false;
        boolean anyPronunciation = false;

        if (!divs.isEmpty()) {
            for (int sectionIdx = 0; sectionIdx < divs.size(); sectionIdx++) {
                List<Element> ps = childElements(divs.get(sectionIdx), "p");
                for (int lineIdx = 0; lineIdx < ps.size(); lineIdx++) {
                    LyricLine line = parseLine(
                        ps.get(lineIdx),
                        sectionIdx + ":" + lineIdx,
                        translationBlock,
                        pronunciationBlock
                    );
                    if (line != null) {
                        lines.add(line);
                        if (!line.translation.isEmpty() || !line.bgTranslation.isEmpty()) {
                            anyTranslation = true;
                        }
                        if (!line.pronunciation.isEmpty() || !line.pronunciationTokens.isEmpty()) {
                            anyPronunciation = true;
                        }
                    }
                }
            }
        } else {
            List<Element> ps = childElements(body, "p");
            for (int lineIdx = 0; lineIdx < ps.size(); lineIdx++) {
                LyricLine line = parseLine(
                    ps.get(lineIdx),
                    "0:" + lineIdx,
                    translationBlock,
                    pronunciationBlock
                );
                if (line != null) {
                    lines.add(line);
                    if (!line.translation.isEmpty() || !line.bgTranslation.isEmpty()) {
                        anyTranslation = true;
                    }
                    if (!line.pronunciation.isEmpty() || !line.pronunciationTokens.isEmpty()) {
                        anyPronunciation = true;
                    }
                }
            }
        }

        return new TtmlDocument(
            timing,
            language,
            spatialOffsetMs,
            translationBlock.language,
            translationBlock.type,
            anyTranslation,
            pronunciationBlock.language,
            anyPronunciation,
            songwriters,
            lines
        );
    }

    /**
     * Converts a parsed {@link TtmlDocument} to LRC / Enhanced LRC text.
     */
    public static String toLrc(TtmlDocument doc, LrcOptions options) {
        if (doc == null || doc.lines.isEmpty()) {
            return "";
        }
        LrcOptions opts = options == null ? new LrcOptions(false, true, false, false) : options;
        long shift = opts.spatial ? doc.spatialOffsetMs : 0L;

        if ("None".equalsIgnoreCase(doc.timing)) {
            List<String> plain = new ArrayList<>();
            for (LyricLine line : doc.lines) {
                if (!line.text.isEmpty()) {
                    plain.add(line.text);
                }
            }
            return joinLines(plain);
        }

        boolean words = opts.syllable && "Word".equalsIgnoreCase(doc.timing);
        List<String> out = new ArrayList<>(doc.lines.size() * 2);

        for (LyricLine line : doc.lines) {
            boolean hasMain = !line.text.isEmpty() || !line.tokens.isEmpty();
            boolean hasBg = !line.bgText.isEmpty() || !line.bgTokens.isEmpty();
            if (!hasMain && !hasBg) {
                continue;
            }
            long beginMs = (!line.tokens.isEmpty() ? line.tokens.get(0).beginMs : line.beginMs) + shift;
            String tag = "[" + formatStamp(beginMs) + "]";

            StringBuilder main = new StringBuilder(tag);
            if (words && !line.tokens.isEmpty()) {
                main.append(formatTimedWords(line.tokens, shift));
                if (hasBg) {
                    if (!line.bgTokens.isEmpty()) {
                        String bgWords = formatTimedWords(line.bgTokens, shift);
                        main.append(' ').append(wrapParenthesesIfNeeded(bgWords, line.bgText));
                    } else {
                        main.append(' ').append(wrapParenthesesIfNeeded(line.bgText, line.bgText));
                    }
                }
            } else {
                main.append(line.text);
                if (hasBg) {
                    if (!line.text.isEmpty()) {
                        main.append(' ');
                    }
                    main.append(wrapParenthesesIfNeeded(line.bgText, line.bgText));
                }
            }
            out.add(main.toString());

            if (opts.pronunciation) {
                String pronLine = buildPronunciationLine(line, words, shift);
                if (!pronLine.isEmpty()) {
                    out.add(tag + pronLine);
                }
            }

            if (opts.translation) {
                String trLine = buildTranslationLine(line);
                if (!trLine.isEmpty()) {
                    out.add(tag + trLine);
                }
            }
        }
        return joinLines(out);
    }

    /**
     * Convenience entry point for converting raw TTML XML according to export settings.
     */
    public static String convertForEmbed(
        String rawTtml,
        LyricsEmbedMode mode,
        boolean syllable,
        boolean translation,
        boolean pronunciation,
        boolean spatial
    ) throws Exception {
        if (rawTtml == null || rawTtml.trim().isEmpty() || mode == null || mode == LyricsEmbedMode.OFF) {
            return "";
        }
        if (mode == LyricsEmbedMode.TTML) {
            return rawTtml.trim();
        }
        TtmlDocument doc = parse(rawTtml);
        return toLrc(doc, new LrcOptions(syllable, translation, pronunciation, spatial));
    }

    private static LyricLine parseLine(
        Element p,
        String fallbackKey,
        LocalizationBlock translationBlock,
        LocalizationBlock pronunciationBlock
    ) {
        String key = attrNS(p, NS_APPLE, "key", fallbackKey);
        Element prNode = pronunciationBlock.entries.get(key);
        boolean isReplacement = "replacement".equalsIgnoreCase(translationBlock.type);
        Element replacementNode = isReplacement ? translationBlock.entries.get(key) : null;
        Element trNode = replacementNode != null ? null : translationBlock.entries.get(key);

        Element bgNode = findSpanByRole(p, "x-bg");
        Element trBgNode = findSpanByRole(trNode, "x-bg");
        Element prBgNode = findSpanByRole(prNode, "x-bg");

        VoiceData main = readVoice(p, trNode, prNode);
        VoiceData bg = readVoice(bgNode, trBgNode, prBgNode);

        if (replacementNode != null) {
            main.text = cleanText(replacementNode);
            main.tokens = readTokens(replacementNode);
            Element bgRepl = findSpanByRole(replacementNode, "x-bg");
            if (bgRepl != null) {
                bg.text = cleanText(bgRepl);
                bg.tokens = readTokens(bgRepl);
            }
        }

        // Separate parenthesized background translation (matching am-hook ttml.mjs).
        String bgTr = stripOuterParens(bg.translation);
        if (bgTr.isEmpty() && !main.translation.isEmpty()) {
            Matcher m = PAREN_GROUP.matcher(main.translation);
            if (m.find()) {
                bgTr = m.group(1).trim();
            }
        }
        if (!bgTr.isEmpty() && !main.translation.isEmpty()) {
            String replaced = main.translation.replace("(" + bgTr + ")", "").trim();
            replaced = replaced.replace("（" + bgTr + "）", "").trim();
            main.translation = collapseSpaces(replaced);
        }
        bg.translation = bgTr;

        long beginMs = parseTimeMs(p.getAttribute("begin"));
        long endMs = parseTimeMs(p.getAttribute("end"));
        return new LyricLine(
            key,
            beginMs,
            endMs,
            main.text,
            main.tokens,
            main.translation,
            main.pronunciation,
            main.pronunciationTokens,
            bg.text,
            bg.tokens,
            bg.translation,
            bg.pronunciation,
            bg.pronunciationTokens
        );
    }

    private static VoiceData readVoice(Element voiceNode, Element trNode, Element prNode) {
        VoiceData data = new VoiceData();
        if (voiceNode == null) {
            data.text = "";
            data.tokens = Collections.emptyList();
            data.translation = trNode == null ? "" : cleanText(trNode);
            data.pronunciation = "";
            data.pronunciationTokens = Collections.emptyList();
            return data;
        }
        Element effectiveTr = trNode != null ? trNode : findSpanByRole(voiceNode, "x-translation");
        Element effectivePr = prNode != null ? prNode : findSpanByRole(voiceNode, "x-roman");

        data.text = cleanText(voiceNode);
        data.tokens = readTokens(voiceNode);
        data.translation = effectiveTr == null ? "" : cleanText(effectiveTr);
        List<WordToken> prTokens = readTokens(effectivePr);
        data.pronunciationTokens = prTokens;
        data.pronunciation = !prTokens.isEmpty() ? "" : (effectivePr == null ? "" : cleanText(effectivePr));
        return data;
    }

    private static List<WordToken> readTokens(Element parent) {
        if (parent == null) {
            return Collections.emptyList();
        }
        List<WordToken> result = new ArrayList<>();
        for (Element span : childElements(parent, "span")) {
            if (!getRole(span).isEmpty()) {
                continue;
            }
            String beginAttr = span.getAttribute("begin");
            String endAttr = span.getAttribute("end");
            if ((beginAttr == null || beginAttr.isEmpty()) && (endAttr == null || endAttr.isEmpty())) {
                continue;
            }
            String text = span.getTextContent();
            if (text == null) {
                text = "";
            }
            Node next = span.getNextSibling();
            boolean spaceAfter = next != null
                && next.getNodeType() == Node.TEXT_NODE
                && next.getNodeValue() != null
                && !next.getNodeValue().isEmpty();
            result.add(new WordToken(parseTimeMs(beginAttr), parseTimeMs(endAttr), text, spaceAfter));
        }
        return result;
    }

    private static LocalizationBlock readLocalization(Element itunesMeta, String collectionTag, String itemTag) {
        Element collection = firstChild(itunesMeta, collectionTag);
        Element source = firstChild(collection, itemTag);
        Map<String, Element> entries = new HashMap<>();
        if (source != null) {
            for (Element textEl : childElements(source, "text")) {
                String forKey = textEl.getAttribute("for");
                if (forKey != null && !forKey.isEmpty()) {
                    entries.put(forKey, textEl);
                }
            }
        }
        String lang = source == null ? "" : attrNS(source, NS_XML, "lang", "");
        String type = source == null ? "" : nonNull(source.getAttribute("type"));
        return new LocalizationBlock(lang, type, entries);
    }

    private static String buildPronunciationLine(LyricLine line, boolean words, long shift) {
        StringBuilder sb = new StringBuilder();
        if (words && !line.pronunciationTokens.isEmpty()) {
            sb.append(formatTimedWords(line.pronunciationTokens, shift));
        } else if (!line.pronunciation.isEmpty()) {
            sb.append(line.pronunciation);
        } else if (!line.pronunciationTokens.isEmpty()) {
            sb.append(joinTokenText(line.pronunciationTokens));
        }
        String bgPron = "";
        if (words && !line.bgPronunciationTokens.isEmpty()) {
            bgPron = formatTimedWords(line.bgPronunciationTokens, shift);
        } else if (!line.bgPronunciation.isEmpty()) {
            bgPron = line.bgPronunciation;
        } else if (!line.bgPronunciationTokens.isEmpty()) {
            bgPron = joinTokenText(line.bgPronunciationTokens);
        }
        if (!bgPron.isEmpty()) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(wrapParenthesesIfNeeded(bgPron, joinTokenText(line.bgPronunciationTokens).isEmpty()
                ? line.bgPronunciation : joinTokenText(line.bgPronunciationTokens)));
        }
        return sb.toString().trim();
    }

    private static String buildTranslationLine(LyricLine line) {
        boolean hasMain = !line.translation.isEmpty();
        boolean hasBg = !line.bgTranslation.isEmpty();
        if (!hasMain && !hasBg) {
            return "";
        }
        if (hasMain && hasBg) {
            return line.translation + " (" + line.bgTranslation + ")";
        }
        return hasMain ? line.translation : "(" + line.bgTranslation + ")";
    }

    private static String formatTimedWords(List<WordToken> tokens, long shift) {
        if (tokens == null || tokens.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int n = tokens.size();
        for (int i = 0; i < n; i++) {
            WordToken tok = tokens.get(i);
            sb.append('<').append(formatStamp(tok.beginMs + shift)).append('>').append(tok.text);
            if (tok.spaceAfter && i < n - 1) {
                sb.append(' ');
            }
        }
        sb.append('<').append(formatStamp(tokens.get(n - 1).endMs + shift)).append('>');
        return sb.toString();
    }

    private static String joinTokenText(List<WordToken> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int n = tokens.size();
        for (int i = 0; i < n; i++) {
            WordToken tok = tokens.get(i);
            sb.append(tok.text);
            if (tok.spaceAfter && i < n - 1) {
                sb.append(' ');
            }
        }
        return sb.toString().trim();
    }

    private static String wrapParenthesesIfNeeded(String formatted, String plainCheck) {
        String check = plainCheck == null ? "" : plainCheck.trim();
        if ((check.startsWith("(") && check.endsWith(")"))
            || (check.startsWith("（") && check.endsWith("）"))) {
            return formatted;
        }
        return "(" + formatted + ")";
    }

    private static String stripOuterParens(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        while (s.length() >= 2
            && ((s.startsWith("(") && s.endsWith(")")) || (s.startsWith("（") && s.endsWith("）")))) {
            s = s.substring(1, s.length() - 1).trim();
        }
        return s;
    }

    private static String cleanText(Element node) {
        if (node == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            short type = child.getNodeType();
            if (type == Node.TEXT_NODE || type == Node.CDATA_SECTION_NODE) {
                sb.append(child.getNodeValue());
            } else if (type == Node.ELEMENT_NODE) {
                Element el = (Element) child;
                if (getRole(el).isEmpty()) {
                    sb.append(el.getTextContent());
                }
            }
        }
        return collapseSpaces(sb.toString());
    }

    private static String collapseSpaces(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        int len = raw.length();
        int start = 0;
        while (start < len && Character.isWhitespace(raw.charAt(start))) {
            start++;
        }
        int end = len;
        while (end > start && Character.isWhitespace(raw.charAt(end - 1))) {
            end--;
        }
        if (start == end) {
            return "";
        }
        StringBuilder sb = new StringBuilder(end - start);
        boolean lastWasSpace = false;
        for (int i = start; i < end; i++) {
            char c = raw.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!lastWasSpace) {
                    sb.append(' ');
                    lastWasSpace = true;
                }
            } else {
                sb.append(c);
                lastWasSpace = false;
            }
        }
        return sb.toString();
    }

    private static Element findSpanByRole(Element parent, String roleName) {
        if (parent == null) {
            return null;
        }
        for (Element span : childElements(parent, "span")) {
            if (roleName.equals(getRole(span))) {
                return span;
            }
        }
        return null;
    }

    private static String getRole(Element el) {
        return attrNS(el, NS_META, "role", "");
    }

    private static String attrNS(Element el, String ns, String localName, String fallback) {
        if (el == null) {
            return fallback;
        }
        String val = el.getAttributeNS(ns, localName);
        if (val != null && !val.isEmpty()) {
            return val;
        }
        // Fallback for XML documents where namespace prefix wasn't bound cleanly.
        if (NS_XML.equals(ns)) {
            val = el.getAttribute("xml:" + localName);
        } else if (NS_APPLE.equals(ns)) {
            val = el.getAttribute("itunes:" + localName);
        } else if (NS_META.equals(ns)) {
            val = el.getAttribute("ttm:" + localName);
        }
        return (val == null || val.isEmpty()) ? fallback : val;
    }

    private static Element firstChild(Element parent, String targetLocalName) {
        if (parent == null) {
            return null;
        }
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node n = nodes.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && targetLocalName.equals(localName((Element) n))) {
                return (Element) n;
            }
        }
        return null;
    }

    private static List<Element> childElements(Element parent, String targetLocalName) {
        if (parent == null) {
            return Collections.emptyList();
        }
        List<Element> list = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node n = nodes.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && targetLocalName.equals(localName((Element) n))) {
                list.add((Element) n);
            }
        }
        return list;
    }

    private static String localName(Element el) {
        String local = el.getLocalName();
        if (local != null && !local.isEmpty()) {
            return local;
        }
        String tag = el.getTagName();
        int colon = tag.indexOf(':');
        return colon >= 0 ? tag.substring(colon + 1) : tag;
    }

    private static String joinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }
}
