package tn.soukplace;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

final class TotpQrCode {
    private static final int SIZE = 256;
    private static final int BLACK = 0x000000;
    private static final int WHITE = 0xFFFFFF;

    private TotpQrCode() {}

    static byte[] png(String enrollmentUri) {
        try {
            BitMatrix matrix = new QRCodeWriter()
                .encode(enrollmentUri, BarcodeFormat.QR_CODE, SIZE, SIZE);
            BufferedImage image = new BufferedImage(
                matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);

            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    image.setRGB(x, y, matrix.get(x, y) ? BLACK : WHITE);
                }
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", output)) {
                throw new IllegalStateException("Encodeur PNG indisponible.");
            }
            return output.toByteArray();
        } catch (WriterException | IOException error) {
            throw new IllegalStateException("Impossible de générer le QR code.", error);
        }
    }
}