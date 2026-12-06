package com.alisimulator.android;

import static org.junit.Assert.*;
import org.junit.Test;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.LZMAOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.zip.CRC32;
import java.util.zip.ZipFile;

public class FirmwareLoaderTest {
    private static FirmwareLoader.Image load(byte[] b) throws Exception {
        return FirmwareLoader.load(new ByteArrayInputStream(b));
    }
    private static void be(byte[] b,int p,long v) { for (int i=0;i<4;i++) b[p+i]=(byte)(v >>> (24-8*i)); }
    private static void le(byte[] b,int p,long v) { for (int i=0;i<4;i++) b[p+i]=(byte)(v >>> (i*8)); }
    private static byte[] chunked(byte[] code) throws Exception {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (LZMAOutputStream lzma = new LZMAOutputStream(compressed,new LZMA2Options(),code.length)) { lzma.write(code); }
        byte[] payload=compressed.toByteArray(), data=new byte[0x100+0x80+payload.length];
        be(data,0,0x23010010); be(data,8,0x100); be(data,12,0x4e435243);
        be(data,0x100,0x01fe0101); be(data,0x104,0x70+payload.length);
        System.arraycopy("maincode".getBytes(StandardCharsets.US_ASCII),0,data,0x110,8);
        System.arraycopy(payload,0,data,0x180,payload.length);
        be(data,0x10c,FirmwareInspector.crc32Mpeg2(data,0x110,data.length));
        return data;
    }
    @Test public void rawBinLoadsUnchanged() throws Exception {
        byte[] raw={1,2,3,4};
        assertArrayEquals(raw,load(raw).code);
    }
    @Test public void absMaincodeIsDecompressedAndChecked() throws Exception {
        byte[] code={0,2,4,6,8,10};
        byte[] abs=chunked(code);
        FirmwareLoader.Image image=load(abs);
        assertArrayEquals(code,image.code);
        assertArrayEquals(abs,image.flash);
        abs[abs.length-1]^=1;
        try { load(abs); fail("corrupt CRC accepted"); } catch(IOException expected) { assertTrue(expected.getMessage().contains("CRC")); }
    }
    @Test public void absWithInvalidChainRejected() throws Exception {
        byte[] abs=new byte[128]; be(abs,0,0x23010010); be(abs,8,1);
        try { load(abs); fail("invalid offset accepted"); } catch(IOException expected) { assertTrue(expected.getMessage().contains("offset")); }
    }
    @Test public void otaRequiresBothCrcs() throws Exception {
        byte[] data=new byte[40]; System.arraycopy("ALIFW01\0".getBytes(StandardCharsets.US_ASCII),0,data,0,8);
        le(data,8,1); le(data,12,4); data[36]=1; data[37]=2; data[38]=3; data[39]=4;
        CRC32 crc=new CRC32(); crc.update(data,36,4); le(data,16,crc.getValue());
        crc.reset(); crc.update(data,0,24); le(data,24,crc.getValue());
        assertArrayEquals(new byte[]{1,2,3,4},load(data).code);
        data[39]++;
        try { load(data); fail("bad payload accepted"); } catch(IOException expected) { assertTrue(expected.getMessage().contains("CRC")); }
    }
    @Test public void bundledReferenceAbsLoadsMaincode() throws Exception {
        File archive=new File(System.getProperty("alisim.reference.zip"));
        try (ZipFile zip=new ZipFile(archive)) {
            FirmwareLoader.Image image=FirmwareLoader.load(zip.getInputStream(zip.getEntry("alisim portable 3/dumps/dump202611220911.abs")));
            assertEquals(9773336,image.code.length);
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(image.code);
            StringBuilder hash=new StringBuilder();
            for (byte b:digest) hash.append(String.format("%02x",b&255));
            assertEquals("76f025bddfdaace40eb42f4706e49c9f585c13557dd166d37c72bb313db4bb2b",hash.toString());
        }
    }
}
