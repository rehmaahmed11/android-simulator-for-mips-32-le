package com.alisimulator.android;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Read-only, bounded inspection. Chunk CRCs are MPEG-2, not ZIP/IEEE CRC-32. */
final class FirmwareInspector {
    static final int MAX_IMAGE_BYTES = 32 * 1024 * 1024;
    private static final int MAX_CHUNKS = 1024;

    static final class Report {
        final int size;
        final String sha1, sha256, format;
        final List<String> chunks;
        final String warning;
        Report(int size, String sha1, String sha256, String format, List<String> chunks, String warning) {
            this.size = size; this.sha1 = sha1; this.sha256 = sha256;
            this.format = format; this.chunks = chunks; this.warning = warning;
        }
    }
    static Report inspect(InputStream in) throws IOException, NoSuchAlgorithmException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[65536];
        int n;
        while ((n = in.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Inspection cancelled");
            if (n > MAX_IMAGE_BYTES - out.size()) throw new IOException("File exceeds the 32 MiB inspection limit");
            out.write(buffer, 0, n);
        }
        byte[] data = out.toByteArray();
        String sha1 = hex(MessageDigest.getInstance("SHA-1").digest(data));
        String sha256 = hex(MessageDigest.getInstance("SHA-256").digest(data));
        List<String> chunks = new ArrayList<>();
        String warning = null;
        String format = "Unrecognized or raw binary";
        if (data.length >= 8 && new String(data, 0, 8, StandardCharsets.US_ASCII).equals("ALIFW01\0")) {
            format = "ALIFW01 OTA (not a flash image)";
        } else if (data.length >= 8 && new String(data, 0, 8, StandardCharsets.US_ASCII).equals("ALIDB\0\0\0")) {
            format = "ALIDB database backup (not a flash image)";
        } else if (data.length >= 0x80 && readBe32(data, 0) == 0x23010010L) {
            format = "ALi chunked flash image (candidate)";
            int pos = 0;
            Set<Integer> visited = new HashSet<>();
            while (true) {
                if (pos < 0 || pos > data.length - 0x80 || !visited.add(pos) || chunks.size() >= MAX_CHUNKS) {
                    warning = "Invalid or truncated chunk chain."; break;
                }
                long id = readBe32(data, pos), length = readBe32(data, pos + 4);
                long next = readBe32(data, pos + 8), crc = readBe32(data, pos + 12);
                if (id == 0 || id == 0xffffffffL) { warning = "Chunk chain terminates at an empty header."; break; }
                long end = (long) pos + 16 + length;
                String crcStatus;
                if (crc == 0x4e435243L) crcStatus = "NCRC (not checked)";
                else if (end > data.length) crcStatus = "truncated";
                else crcStatus = crc32Mpeg2(data, pos + 16, (int) end) == crc ? "CRC matches" : "CRC mismatch";
                chunks.add(String.format(Locale.US, "0x%06X  %s  [%s]", pos, name(data, pos + 16), crcStatus));
                if (end > data.length) { warning = "Chunk extends beyond the file."; break; }
                if (next == 0) break;
                long target = (long) pos + next;
                if (next < 0x80 || target > data.length - 0x80) { warning = "Invalid next-chunk offset."; break; }
                pos = (int) target;
            }
        }
        return new Report(data.length, sha1, sha256, format, chunks, warning);
    }
    private static String name(byte[] bytes, int start) {
        int end = start;
        while (end < start + 16 && bytes[end] != 0 && (bytes[end] & 255) != 255) end++;
        StringBuilder result = new StringBuilder();
        for (int i = start; i < end; i++) {
            int b = bytes[i] & 255;
            result.append(b >= 32 && b < 127 ? (char)b : '?');
        }
        return result.length() == 0 ? "(unnamed)" : result.toString();
    }
    static long readBe32(byte[] b, int p) {
        return ((long)(b[p] & 255) << 24) | ((long)(b[p+1] & 255) << 16) |
                ((long)(b[p+2] & 255) << 8) | (b[p+3] & 255L);
    }
    static long crc32Mpeg2(byte[] b, int start, int end) {
        int crc = 0xffffffff;
        for (int i = start; i < end; i++) {
            crc ^= (b[i] & 255) << 24;
            for (int bit = 0; bit < 8; bit++) crc = (crc << 1) ^ ((crc < 0) ? 0x04c11db7 : 0);
        }
        return crc & 0xffffffffL;
    }
    private static String hex(byte[] bytes) {
        char[] alphabet = "0123456789abcdef".toCharArray(), result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) { result[2*i] = alphabet[(bytes[i] & 255) >>> 4]; result[2*i+1] = alphabet[bytes[i] & 15]; }
        return new String(result);
    }
}
