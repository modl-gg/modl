package gg.modl.backend.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ImageFormatTest {
    @Test
    void recognizesEveryAcceptedImageSignature() {
        assertEquals(Optional.of("image/png"), contentTypeOf(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13}));
        assertEquals(Optional.of("image/jpeg"), contentTypeOf(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDB}));
        assertEquals(Optional.of("image/gif"), contentTypeOf(ascii("GIF87a")));
        assertEquals(Optional.of("image/gif"), contentTypeOf(ascii("GIF89a")));
        assertEquals(Optional.of("image/webp"), contentTypeOf(ascii("RIFF\u0010\u0000\u0000\u0000WEBPVP8 ")));
    }

    @Test
    void refusesTextAndOtherContainers() {
        assertEquals(Optional.empty(), contentTypeOf(ascii("this is plain text")));
        assertEquals(Optional.empty(), contentTypeOf(ascii("<svg xmlns=\"http://www.w3.org/2000/svg\"/>")));
        assertEquals(Optional.empty(), contentTypeOf(ascii("RIFF\u0010\u0000\u0000\u0000WAVEfmt ")));
        assertEquals(Optional.empty(), contentTypeOf(ascii("%PDF-1.7")));
    }

    @Test
    void refusesHeadersShorterThanTheirSignature() {
        assertEquals(Optional.empty(), contentTypeOf(new byte[] {(byte) 0x89, 'P', 'N', 'G'}));
        assertEquals(Optional.empty(), contentTypeOf(ascii("RIFF\u0010\u0000\u0000\u0000WEB")));
        assertEquals(Optional.empty(), contentTypeOf(new byte[0]));
    }

    @Test
    void readsOnlyTheHeaderFromAStream() throws Exception {
        ByteArrayInputStream data = new ByteArrayInputStream(ascii("GIF89a and the rest of a large image"));

        assertEquals(Optional.of(ImageFormat.GIF89A), ImageFormat.detect(data));
        assertEquals(ascii("GIF89a and the rest of a large image").length - ImageFormat.HEADER_BYTES, data.available());
    }

    @Test
    void everyFormatHasTheExtensionOfItsContentType() {
        assertEquals(".png", ImageFormat.PNG.extension());
        assertEquals(".jpg", ImageFormat.JPEG.extension());
        assertEquals(".gif", ImageFormat.GIF87A.extension());
        assertEquals(".gif", ImageFormat.GIF89A.extension());
        assertEquals(".webp", ImageFormat.WEBP.extension());
    }

    private static Optional<String> contentTypeOf(byte[] header) {
        return ImageFormat.detect(header).map(ImageFormat::contentType);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
