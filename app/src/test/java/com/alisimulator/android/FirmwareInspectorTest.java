package com.alisimulator.android;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class FirmwareInspectorTest {
    @Test public void mpeg2CrcCheckVector() {
        byte[] data = "123456789".getBytes(StandardCharsets.US_ASCII);
        assertEquals  (0x0376e6e7L, FirmwareInspector.crc32Mpeg2(data, 0, data.length));
    }
    @Test public void recognizesOtaWithoutMistakingItForFlash() throws Exception {
        FirmwareInspector.Report r = FirmwareInspector.inspect(new ByteArrayInputStream("ALIFW01\0".getBytes(StandardCharsets.US_ASCII)));
        assertTrue(r.format.contains("OTA"));
        assertEquals(8, r.size);
        assertEquals(64, r.sha256.length());
    }
    @Test public void rejectsInvalidNextChunkWithoutReadingOutsideBuffer() throws Exception {
        byte[] image = new byte[128];
        image[0]=0x23; image[1]=0x01; image[2]=0x00; image[3]=0x10;
        image[11]=1; // next offset too short
        image[12]='N'; image[13]='C'; image[14]='R'; image[15]='C';
        FirmwareInspector.Report r = FirmwareInspector.inspect(new ByteArrayInputStream(image));
        assertEquals(1, r.chunks.size());
        assertNotNull(r.warning);
    }
    @Test public void truncatedChunkIsReported() throws Exception {
        byte[] image = new byte[128];
        image[0]=0x23; image[1]=0x01; image[3]=0x10;
        image[6]=1; // length 256
        FirmwareInspector.Report r = FirmwareInspector.inspect(new ByteArrayInputStream(image));
        assertNotNull(r.warning);
        assertTrue(r.chunks.get(0).contains("truncated"));
    }
}
