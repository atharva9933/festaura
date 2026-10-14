package com.festaura.service;

import com.festaura.model.User;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QrPassServiceTest {

    private static final byte[] SECRET = "0123456789abcdef-test-secret".getBytes(StandardCharsets.UTF_8);

    private static User user(int id, Integer college) {
        User u = new User();
        u.setUserId(id);
        u.setCollegeId(college);
        return u;
    }

    @Test
    void signedPayloadVerifies() {
        QrPassService svc = new QrPassService(SECRET);
        String payload = svc.payloadFor(user(42, 7));
        assertTrue(payload.startsWith("FA1|42|7|"));
        assertEquals(new QrPassService.Pass(42, 7), svc.verify(payload));
        assertEquals(new QrPassService.Pass(42, 7), svc.verify("  " + payload + "\n"));
    }

    @Test
    void participantWithoutCollegeGetsZero() {
        QrPassService svc = new QrPassService(SECRET);
        assertEquals(new QrPassService.Pass(5, 0), svc.verify(svc.payloadFor(user(5, null))));
    }

    @Test
    void tamperedPayloadsAreRejected() {
        QrPassService svc = new QrPassService(SECRET);
        String payload = svc.payloadFor(user(42, 7));
        String otherUser = payload.replace("FA1|42|", "FA1|43|");
        String otherCollege = payload.replace("|7|", "|8|");
        String badSig = payload.substring(0, payload.length() - 1) + (payload.endsWith("0") ? "1" : "0");
        assertNull(svc.verify(otherUser));
        assertNull(svc.verify(otherCollege));
        assertNull(svc.verify(badSig));
    }

    @Test
    void malformedInputIsRejectedNotThrown() {
        QrPassService svc = new QrPassService(SECRET);
        assertNull(svc.verify(null));
        assertNull(svc.verify(""));
        assertNull(svc.verify("hello"));
        assertNull(svc.verify("FA1|1|2"));
        assertNull(svc.verify("FA1|1|2|3|4"));
        assertNull(svc.verify("XX9|1|2|abc"));
        assertNull(svc.verify("FA1|x|y|abc"));
    }

    @Test
    void passFromAnotherInstallIsRejected() {
        String payload = new QrPassService(SECRET).payloadFor(user(1, 1));
        QrPassService other = new QrPassService("a-completely-different-secret".getBytes(StandardCharsets.UTF_8));
        assertNull(other.verify(payload));
    }

    @Test
    void shortSecretIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new QrPassService(new byte[4]));
        assertThrows(IllegalArgumentException.class, () -> new QrPassService(null));
    }

    @Test
    void pngIsARealImage() {
        QrPassService svc = new QrPassService(SECRET);
        byte[] png = svc.png(svc.payloadFor(user(1, 1)), 200);
        assertNotNull(png);
        assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, java.util.Arrays.copyOf(png, 4));
        assertTrue(png.length > 200);
    }
}
