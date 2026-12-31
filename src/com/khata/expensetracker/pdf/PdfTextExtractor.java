package com.khata.expensetracker.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Pure-Java minimal PDF text extractor for digital payment receipts.
 * Supports uncompressed and FlateDecode content streams, literal/hex strings,
 * Tj/TJ/'/" operators, and ToUnicode CMap decoding.
 */
public final class PdfTextExtractor {
    private static final int MAX_PDF_BYTES = 12 * 1024 * 1024;
    private static final int MAX_STREAM_BYTES = 4 * 1024 * 1024;
    private static final int MAX_TOTAL_EXTRACTED_BYTES = 8 * 1024 * 1024;
    private static final int MAX_STREAMS = 64;

    private PdfTextExtractor() {}

    public static String extract(InputStream in) throws IOException {
        byte[] data = readAll(in, MAX_PDF_BYTES);
        return extract(data);
    }

    public static String extract(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0) return "";

        List<byte[]> streams = new ArrayList<>();
        Map<Integer, String> cmap = new HashMap<>();
        int cmapKeyBytes = 2;

        // Pass 1: find streams, inflate FlateDecode, collect ToUnicode CMaps.
        int pos = 0;
        int totalDecoded = 0;
        int streamCount = 0;
        while (pos < pdfBytes.length && streamCount < MAX_STREAMS && totalDecoded < MAX_TOTAL_EXTRACTED_BYTES) {
            int streamPos = indexOf(pdfBytes, "stream", pos);
            if (streamPos < 0) break;

            int dataStart = -1;
            if (streamPos + 7 < pdfBytes.length && pdfBytes[streamPos + 6] == '\r' && pdfBytes[streamPos + 7] == '\n') {
                dataStart = streamPos + 8;
            } else if (streamPos + 6 < pdfBytes.length && pdfBytes[streamPos + 6] == '\n') {
                dataStart = streamPos + 7;
            } else {
                pos = streamPos + 6;
                continue;
            }

            // Ensure "stream" is not part of a word like "endstream".
            if (streamPos > 0) {
                byte prev = pdfBytes[streamPos - 1];
                if (isAlphaNum(prev)) {
                    pos = streamPos + 6;
                    continue;
                }
            }

            int endPos = indexOf(pdfBytes, "endstream", dataStart);
            if (endPos < 0) break;

            int dataEnd = endPos;
            while (dataEnd > dataStart && (pdfBytes[dataEnd - 1] == '\r' || pdfBytes[dataEnd - 1] == '\n')) {
                dataEnd--;
            }

            String dict = readPrecedingDict(pdfBytes, streamPos);
            boolean isImage = dict.contains("/Subtype") && dict.contains("/Image");
            boolean isFlate = dict.contains("/FlateDecode") || dict.contains("/Fl");

            if (!isImage && dataEnd > dataStart) {
                int budget = MAX_TOTAL_EXTRACTED_BYTES - totalDecoded;
                byte[] raw = slice(pdfBytes, dataStart, dataEnd);
                byte[] decoded = isFlate ? inflate(raw, Math.min(MAX_STREAM_BYTES, budget)) : raw;
                if (decoded != null && decoded.length > 0 && decoded.length <= budget) {
                    streamCount++;
                    totalDecoded += decoded.length;
                    String asAscii = new String(decoded, 0, Math.min(decoded.length, 4096), StandardCharsets.ISO_8859_1);
                    if (asAscii.contains("begincmap") || asAscii.contains("beginbfchar") || asAscii.contains("beginbfrange")) {
                        // shortcut: merges CMaps across fonts; upgrade to per-font /ToUnicode mapping if a receipt mixes conflicting CIDs.
                        String fullCmap = new String(decoded, StandardCharsets.ISO_8859_1);
                        int detectedWidth = parseCMap(fullCmap, cmap);
                        if (detectedWidth == 1 || detectedWidth == 2) cmapKeyBytes = detectedWidth;
                    } else {
                        streams.add(decoded);
                    }
                }
            }

            pos = endPos + 9;
        }

        // Pass 2: extract text from BT..ET blocks in content streams.
        StringBuilder out = new StringBuilder();
        for (byte[] s : streams) {
            String text = extractFromContentStream(s, cmap, cmapKeyBytes);
            if (!text.isEmpty()) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
                out.append(text);
            }
        }
        return normalizeLines(out.toString());
    }

    private static String extractFromContentStream(byte[] stream, Map<Integer, String> cmap, int cmapKeyBytes) {
        String s = new String(stream, StandardCharsets.ISO_8859_1);
        if (!s.contains("BT") || !s.contains("ET")) return "";

        StringBuilder out = new StringBuilder();
        int i = 0;
        int n = s.length();
        boolean inText = false;
        float lastY = Float.NaN;
        List<String> operands = new ArrayList<>();
        StringBuilder currentArrayText = null;

        while (i < n) {
            char c = s.charAt(i);
            if (isWs(c)) {
                i++;
                continue;
            }
            if (c == '%') {
                while (i < n && s.charAt(i) != '\n' && s.charAt(i) != '\r') i++;
                continue;
            }
            if (c == '(') {
                int[] next = new int[1];
                String str = readLiteralString(s, i, cmap, cmapKeyBytes, next);
                i = next[0];
                if (currentArrayText != null) {
                    currentArrayText.append(str);
                } else {
                    operands.add("S:" + str);
                }
                continue;
            }
            if (c == '<') {
                if (i + 1 < n && s.charAt(i + 1) == '<') {
                    int end = s.indexOf(">>", i + 2);
                    i = end < 0 ? n : end + 2;
                    continue;
                }
                int end = s.indexOf('>', i + 1);
                if (end < 0) break;
                String hex = s.substring(i + 1, end);
                String str = decodeHexString(hex, cmap, cmapKeyBytes);
                i = end + 1;
                if (currentArrayText != null) {
                    currentArrayText.append(str);
                } else {
                    operands.add("S:" + str);
                }
                continue;
            }
            if (c == '[') {
                currentArrayText = new StringBuilder();
                i++;
                continue;
            }
            if (c == ']') {
                if (currentArrayText != null) {
                    operands.add("S:" + currentArrayText.toString());
                    currentArrayText = null;
                }
                i++;
                continue;
            }
            if (c == '/') {
                int start = i + 1;
                i++;
                while (i < n && !isDelimOrWs(s.charAt(i))) i++;
                operands.add("N:" + s.substring(start, i));
                continue;
            }

            // Read number or operator token.
            int start = i;
            while (i < n && !isDelimOrWs(s.charAt(i))) i++;
            String tok = s.substring(start, i);

            if (currentArrayText != null) {
                // Inside TJ array: large negative kerning number acts as word space.
                Float num = parseFloatOrNull(tok);
                if (num != null && num < -120f) {
                    if (currentArrayText.length() > 0 && currentArrayText.charAt(currentArrayText.length() - 1) != ' ') {
                        currentArrayText.append(' ');
                    }
                }
                continue;
            }

            if (isNumberToken(tok)) {
                operands.add("V:" + tok);
                continue;
            }

            // Operator handling.
            if ("BT".equals(tok)) {
                inText = true;
                lastY = Float.NaN;
            } else if ("ET".equals(tok)) {
                if (inText && out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append('\n');
                }
                inText = false;
            } else if (inText) {
                if ("Tj".equals(tok) || "TJ".equals(tok)) {
                    for (int k = operands.size() - 1; k >= 0; k--) {
                        String op = operands.get(k);
                        if (op.startsWith("S:")) {
                            out.append(op.substring(2));
                            break;
                        }
                    }
                } else if ("'".equals(tok) || "\"".equals(tok)) {
                    appendNewlineIfNeeded(out);
                    for (int k = operands.size() - 1; k >= 0; k--) {
                        String op = operands.get(k);
                        if (op.startsWith("S:")) {
                            out.append(op.substring(2));
                            break;
                        }
                    }
                } else if ("T*".equals(tok)) {
                    appendNewlineIfNeeded(out);
                } else if (("Td".equals(tok) || "TD".equals(tok)) && operands.size() >= 2) {
                    Float ty = parseOperandFloat(operands.get(operands.size() - 1));
                    Float tx = parseOperandFloat(operands.get(operands.size() - 2));
                    if (ty != null && Math.abs(ty) > 2f) {
                        appendNewlineIfNeeded(out);
                    } else if (tx != null && tx > 4f) {
                        appendSpaceIfNeeded(out);
                    }
                } else if ("Tm".equals(tok) && operands.size() >= 6) {
                    Float y = parseOperandFloat(operands.get(operands.size() - 1));
                    if (y != null && !Float.isNaN(lastY) && Math.abs(y - lastY) > 2f) {
                        appendNewlineIfNeeded(out);
                    } else if (y != null && !Float.isNaN(lastY)) {
                        appendSpaceIfNeeded(out);
                    }
                    if (y != null) lastY = y;
                }
            }
            operands.clear();
        }
        return out.toString();
    }

    private static int parseCMap(String cmapText, Map<Integer, String> outMap) {
        int keyBytes = 2;
        int idx = 0;
        while ((idx = cmapText.indexOf("beginbfchar", idx)) >= 0) {
            int end = cmapText.indexOf("endbfchar", idx);
            if (end < 0) break;
            String block = cmapText.substring(idx + 11, end);
            int p = 0;
            while (p < block.length()) {
                int s1 = block.indexOf('<', p);
                if (s1 < 0) break;
                int e1 = block.indexOf('>', s1);
                if (e1 < 0) break;
                int s2 = block.indexOf('<', e1 + 1);
                if (s2 < 0) break;
                int e2 = block.indexOf('>', s2);
                if (e2 < 0) break;
                String srcHex = cleanHex(block.substring(s1 + 1, e1));
                String dstHex = cleanHex(block.substring(s2 + 1, e2));
                if (srcHex.length() == 2) keyBytes = 1;
                Integer code = parseHexInt(srcHex);
                if (code != null) {
                    outMap.put(code, hexToUtf16(dstHex));
                }
                p = e2 + 1;
            }
            idx = end + 9;
        }

        idx = 0;
        while ((idx = cmapText.indexOf("beginbfrange", idx)) >= 0) {
            int end = cmapText.indexOf("endbfrange", idx);
            if (end < 0) break;
            String block = cmapText.substring(idx + 12, end);
            int p = 0;
            while (p < block.length()) {
                int s1 = block.indexOf('<', p);
                if (s1 < 0) break;
                int e1 = block.indexOf('>', s1);
                if (e1 < 0) break;
                int s2 = block.indexOf('<', e1 + 1);
                if (s2 < 0) break;
                int e2 = block.indexOf('>', s2);
                if (e2 < 0) break;
                String startHex = cleanHex(block.substring(s1 + 1, e1));
                String endHex = cleanHex(block.substring(s2 + 1, e2));
                if (startHex.length() == 2) keyBytes = 1;
                Integer startCode = parseHexInt(startHex);
                Integer endCode = parseHexInt(endHex);

                int next = e2 + 1;
                while (next < block.length() && isWs(block.charAt(next))) next++;
                if (next >= block.length()) break;

                if (block.charAt(next) == '<') {
                    int e3 = block.indexOf('>', next + 1);
                    if (e3 < 0) break;
                    String dstHex = cleanHex(block.substring(next + 1, e3));
                    Integer dstBase = parseHexInt(dstHex);
                    if (startCode != null && endCode != null && dstBase != null && endCode >= startCode && endCode - startCode < 4096) {
                        for (int c = startCode; c <= endCode; c++) {
                            int mapped = dstBase + (c - startCode);
                            outMap.put(c, new String(Character.toChars(mapped)));
                        }
                    }
                    p = e3 + 1;
                } else if (block.charAt(next) == '[') {
                    int arrEnd = block.indexOf(']', next + 1);
                    if (arrEnd < 0) break;
                    String arr = block.substring(next + 1, arrEnd);
                    int ap = 0;
                    int c = startCode == null ? 0 : startCode;
                    while (ap < arr.length() && (endCode == null || c <= endCode)) {
                        int as = arr.indexOf('<', ap);
                        if (as < 0) break;
                        int ae = arr.indexOf('>', as + 1);
                        if (ae < 0) break;
                        outMap.put(c, hexToUtf16(cleanHex(arr.substring(as + 1, ae))));
                        c++;
                        ap = ae + 1;
                    }
                    p = arrEnd + 1;
                } else {
                    p = next + 1;
                }
            }
            idx = end + 10;
        }
        return keyBytes;
    }

    private static String readLiteralString(String s, int start, Map<Integer, String> cmap, int keyBytes, int[] nextOut) {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        int i = start + 1;
        int depth = 1;
        while (i < s.length() && depth > 0) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(i + 1);
                if (n == 'n') { raw.write('\n'); i += 2; }
                else if (n == 'r') { raw.write('\r'); i += 2; }
                else if (n == 't') { raw.write('\t'); i += 2; }
                else if (n == 'b') { raw.write('\b'); i += 2; }
                else if (n == 'f') { raw.write('\f'); i += 2; }
                else if (n == '(' || n == ')' || n == '\\') { raw.write(n); i += 2; }
                else if (n == '\r' && i + 2 < s.length() && s.charAt(i + 2) == '\n') { i += 3; }
                else if (n == '\n' || n == '\r') { i += 2; }
                else if (n >= '0' && n <= '7') {
                    int oct = 0;
                    int count = 0;
                    i++;
                    while (i < s.length() && count < 3 && s.charAt(i) >= '0' && s.charAt(i) <= '7') {
                        oct = (oct << 3) + (s.charAt(i) - '0');
                        i++;
                        count++;
                    }
                    raw.write(oct & 0xFF);
                } else {
                    raw.write(n);
                    i += 2;
                }
            } else if (c == '(') {
                depth++;
                raw.write(c);
                i++;
            } else if (c == ')') {
                depth--;
                if (depth > 0) raw.write(c);
                i++;
            } else {
                raw.write(c & 0xFF);
                i++;
            }
        }
        nextOut[0] = i;
        return decodeBytes(raw.toByteArray(), cmap, keyBytes, false);
    }

    private static String decodeHexString(String rawHex, Map<Integer, String> cmap, int keyBytes) {
        String hex = cleanHex(rawHex);
        if (hex.isEmpty()) return "";
        if ((hex.length() & 1) == 1) hex += "0";
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0) hi = 0;
            if (lo < 0) lo = 0;
            bytes[i] = (byte) ((hi << 4) | lo);
        }
        return decodeBytes(bytes, cmap, keyBytes, true);
    }

    private static String decodeBytes(byte[] bytes, Map<Integer, String> cmap, int keyBytes, boolean wasHex) {
        if (bytes.length == 0) return "";
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        }
        if (wasHex && !cmap.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            int step = (keyBytes == 2 && (bytes.length % 2 == 0)) ? 2 : 1;
            int hits = 0;
            int total = 0;
            for (int i = 0; i + step <= bytes.length; i += step) {
                total++;
                int code = step == 2
                        ? (((bytes[i] & 0xFF) << 8) | (bytes[i + 1] & 0xFF))
                        : (bytes[i] & 0xFF);
                String mapped = cmap.get(code);
                if (mapped != null) {
                    hits++;
                    sb.append(mapped);
                } else {
                    sb.append(code >= 0x20 && code <= 0x7E ? (char) code : ' ');
                }
            }
            if (hits > 0 && hits * 2 >= total) return sb.toString();
        }
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static String hexToUtf16(String hex) {
        if (hex.isEmpty()) return "";
        if (hex.length() == 2) {
            Integer v = parseHexInt(hex);
            return v == null ? "" : String.valueOf((char) v.intValue());
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 4 <= hex.length(); i += 4) {
            Integer v = parseHexInt(hex.substring(i, i + 4));
            if (v != null && v > 0) sb.append((char) v.intValue());
        }
        return sb.toString();
    }

    private static String readPrecedingDict(byte[] pdf, int streamPos) {
        int lookback = Math.max(0, streamPos - 1024);
        String head = new String(pdf, lookback, streamPos - lookback, StandardCharsets.ISO_8859_1);
        int dictStart = head.lastIndexOf("<<");
        return dictStart >= 0 ? head.substring(dictStart) : head;
    }

    private static byte[] inflate(byte[] compressed, int maxBytes) {
        Inflater inflater = new Inflater();
        inflater.setInput(compressed);
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(compressed.length * 3, 65536));
        byte[] buf = new byte[4096];
        try {
            while (!inflater.finished() && out.size() < maxBytes) {
                int count = inflater.inflate(buf);
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break;
                } else {
                    out.write(buf, 0, Math.min(count, maxBytes - out.size()));
                }
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    private static byte[] readAll(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int read;
        while ((read = in.read(buf)) >= 0) {
            if (out.size() + read > maxBytes) {
                throw new IOException("PDF exceeds size limit");
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private static int indexOf(byte[] hay, String needle, int from) {
        int nLen = needle.length();
        outer:
        for (int i = from; i <= hay.length - nLen; i++) {
            for (int j = 0; j < nLen; j++) {
                if ((hay[i + j] & 0xFF) != needle.charAt(j)) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static byte[] slice(byte[] data, int from, int to) {
        byte[] copy = new byte[to - from];
        System.arraycopy(data, from, copy, 0, copy.length);
        return copy;
    }

    private static String normalizeLines(String raw) {
        String[] lines = raw.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            String cleaned = line.replace('\u00A0', ' ').replaceAll("[ \\t]+", " ").trim();
            if (!cleaned.isEmpty()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(cleaned);
            }
        }
        return sb.toString();
    }

    private static void appendNewlineIfNeeded(StringBuilder out) {
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
    }

    private static void appendSpaceIfNeeded(StringBuilder out) {
        if (out.length() > 0) {
            char last = out.charAt(out.length() - 1);
            if (last != ' ' && last != '\n') out.append(' ');
        }
    }

    private static String cleanHex(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.digit(c, 16) >= 0) sb.append(c);
        }
        return sb.toString();
    }

    private static Integer parseHexInt(String hex) {
        if (hex.isEmpty() || hex.length() > 8) return null;
        try {
            return Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Float parseFloatOrNull(String s) {
        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Float parseOperandFloat(String op) {
        return op.startsWith("V:") ? parseFloatOrNull(op.substring(2)) : null;
    }

    private static boolean isNumberToken(String tok) {
        if (tok.isEmpty()) return false;
        char c = tok.charAt(0);
        return (c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.';
    }

    private static boolean isAlphaNum(byte b) {
        int c = b & 0xFF;
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }

    private static boolean isWs(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == 0;
    }

    private static boolean isDelimOrWs(char c) {
        return isWs(c) || c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '/' || c == '%';
    }
}
