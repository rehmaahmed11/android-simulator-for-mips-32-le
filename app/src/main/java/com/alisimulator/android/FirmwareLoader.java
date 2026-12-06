package com.alisimulator.android;

import org.tukaani.xz.LZMAInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

/** Bounded file decoding for the experimental direct-maincode runner. No flash boot. */
final class FirmwareLoader {
    static final int MAX_FILE = 32 * 1024 * 1024;
    static final int MAX_CODE = 32 * 1024 * 1024 - 0x200;
    private static final int LZMA_MEMORY_KIB = 64 * 1024;

    static final class Image {
        final byte[] code;
        final String kind;
        final byte[] flash;
        Image(byte[] code, String kind) { this(code, kind, null); }
        Image(byte[] code, String kind, byte[] flash) { this.code = code; this.kind = kind; this.flash = flash; }
    }
    static Image load(InputStream input) throws IOException {
        byte[] data = readBounded(input, MAX_FILE);
        if (data.length == 0) throw new IOException("Firmware file is empty");
        if (starts(data, "ALIDB\0\0\0")) throw new IOException("This is a database backup, not firmware");
        if (starts(data, "ALIFW01\0")) return ota(data);
        if (isChunked(data)) return chunked(data);
        // A raw binary could also be a non-ALi dump. Its architecture and load
        // address cannot be determined reliably from a file extension alone.
        if (data.length > MAX_CODE) throw new IOException("Raw binary exceeds the 32 MiB guest RAM limit");
        return new Image(data, "Raw binary (assumed C3503 maincode at 0x80000200)");
    }
    private static boolean starts(byte[] data, String magic) {
        byte[] prefix = magic.getBytes(StandardCharsets.US_ASCII);
        if (data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) if (data[i] != prefix[i]) return false;
        return true;
    }
    private static boolean isChunked(byte[] data) {
        if (data.length < 0x80) return false;
        // Other ALi bootloader chunk IDs exist, so also recognize the header name.
        return FirmwareInspector.readBe32(data, 0) == 0x23010010L ||
                startsAt(data, 0x10, "bootloader");
    }
    private static boolean startsAt(byte[] data, int at, String text) {
        byte[] b = text.getBytes(StandardCharsets.US_ASCII);
        if (at > data.length - b.length) return false;
        for (int i=0;i<b.length;i++) if (data[at+i] != b[i]) return false;
        return true;
    }
    private static Image chunked(byte[] data) throws IOException {
        if (data.length > 0x1000000) throw new IOException("Flash images larger than 16 MiB are not supported");
        int offset=0;
        for (int count=0; count<1024; count++) {
            if (offset < 0 || offset > data.length - 0x80) throw new IOException("Truncated ALi chunk header");
            long id=FirmwareInspector.readBe32(data, offset), length=FirmwareInspector.readBe32(data, offset+4);
            long next=FirmwareInspector.readBe32(data, offset+8), crc=FirmwareInspector.readBe32(data, offset+12);
            if (id==0 || id==0xffffffffL) throw new IOException("No maincode chunk in ALi image");
            long end=(long)offset+16+length;
            if (end>data.length) throw new IOException("Truncated ALi chunk");
            if ((id>>>16)==0x01fe || startsAt(data,offset+16,"maincode")) {
                if (length < 0x70+13) throw new IOException("Invalid ALi maincode chunk");
                if (crc!=0x4e435243L && FirmwareInspector.crc32Mpeg2(data,offset+16,(int)end)!=crc)
                    throw new IOException("ALi maincode CRC mismatch");
                try (InputStream lzma=new LZMAInputStream(new ByteArrayInputStream(data,offset+0x80,(int)end-offset-0x80), LZMA_MEMORY_KIB)) {
                    byte[] code=readBounded(lzma,MAX_CODE);
                    if (code.length==0) throw new IOException("ALi maincode is empty");
                    return new Image(code,"ALi flash maincode (direct load; bootloader skipped)", data);
                } catch (OutOfMemoryError error) {
                    throw new IOException("Not enough memory to decompress firmware", error);
                }
            }
            if (next==0 && offset==0 && length>0) {
                // Desktop AliSimulator's special first-chunk fallback.
                long fallback=length+0x80;
                if (fallback<=data.length-0x80) next=fallback;
            }
            if (next==0) break;
            long target=(long)offset+next;
            if (next<0x80 || target>data.length-0x80) throw new IOException("Invalid ALi next-chunk offset");
            offset=(int)target;
        }
        throw new IOException("No supported LZMA maincode found in ALi image");
    }
    private static Image ota(byte[] data) throws IOException {
        if (data.length<36) throw new IOException("Truncated ALIFW01 header");
        long version=le32(data,8), length=le32(data,12);
        if (version!=1 || length==0 || length>MAX_CODE || length != data.length-36L)
            throw new IOException("Invalid ALIFW01 version or payload length");
        CRC32 crc=new CRC32(); crc.update(data,0,24);
        if (crc.getValue()!=le32(data,24)) throw new IOException("ALIFW01 header CRC mismatch");
        crc.reset(); crc.update(data,36,(int)length);
        if (crc.getValue()!=le32(data,16)) throw new IOException("ALIFW01 payload CRC mismatch");
        return new Image(Arrays.copyOfRange(data,36,data.length),"ALIFW01 flat payload");
    }
    private static long le32(byte[] b,int p) {
        return (b[p]&255L) | ((b[p+1]&255L)<<8) | ((b[p+2]&255L)<<16) | ((b[p+3]&255L)<<24);
    }
    private static byte[] readBounded(InputStream input,int max) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] b=new byte[65536]; int n;
        while ((n=input.read(b))!=-1) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Loading cancelled");
            if (n>max-out.size()) throw new IOException("Firmware exceeds the supported size limit");
            out.write(b,0,n);
        }
        return out.toByteArray();
    }
}
