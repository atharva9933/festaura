package com.festaura.service;

import com.festaura.model.User;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;

/**
 * Feature 5 entry pass. The QR text is {@code FA1|userId|collegeId|signature}, where the signature is
 * an HMAC-SHA256 over the first three fields, so a pass can't be forged or edited without the secret.
 * Which events the holder may enter is checked live at the gate, not baked into the code.
 */
public class QrPassService {

    private static final String PREFIX = "FA1";
    private static final int SIG_HEX_CHARS = 24;

    public record Pass(int userId, int collegeId) {
    }

    private final byte[] secret;

    public QrPassService() {
        this(loadOrCreateSecret());
    }

    public QrPassService(byte[] secret) {
        if (secret == null || secret.length < 16) {
            throw new IllegalArgumentException("QR secret must be at least 16 bytes");
        }
        this.secret = secret.clone();
    }

    public String payloadFor(User participant) {
        return payload(participant.getUserId(), participant.getCollegeId() == null ? 0 : participant.getCollegeId());
    }

    String payload(int userId, int collegeId) {
        String body = PREFIX + "|" + userId + "|" + collegeId;
        return body + "|" + sign(body);
    }

    /** The pass encoded in the text, or null when it is malformed or the signature doesn't match. */
    public Pass verify(String payload) {
        if (payload == null) return null;
        String[] f = payload.trim().split("\\|");
        if (f.length != 4 || !PREFIX.equals(f[0])) return null;
        String expected = sign(f[0] + "|" + f[1] + "|" + f[2]);
        boolean ok = MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                f[3].toLowerCase().getBytes(StandardCharsets.UTF_8));
        if (!ok) return null;
        try {
            return new Pass(Integer.parseInt(f[1]), Integer.parseInt(f[2]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public byte[] png(String payload, int size) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size,
                    Map.of(EncodeHintType.MARGIN, 2));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("Could not draw QR code: " + e.getMessage(), e);
        }
    }

    private String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            String hex = HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
            return hex.substring(0, SIG_HEX_CHARS);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }

    /** Per-machine random secret kept in ~/.festaura/qr.secret, created on first use. */
    private static byte[] loadOrCreateSecret() {
        Path file = Paths.get(System.getProperty("user.home"), ".festaura", "qr.secret");
        try {
            if (Files.exists(file)) {
                byte[] existing = Files.readAllBytes(file);
                if (existing.length >= 16) return existing;
            }
            byte[] fresh = new byte[32];
            new SecureRandom().nextBytes(fresh);
            Files.createDirectories(file.getParent());
            Files.write(file, fresh);
            return fresh;
        } catch (IOException e) {
            throw new IllegalStateException("Could not read or create " + file + ": " + e.getMessage(), e);
        }
    }
}
