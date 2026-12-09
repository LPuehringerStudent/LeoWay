package at.leoway.api.appeal;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class AppealTokensTest {
    @Test
    void tokenIs32BytesBase64UrlWithoutPadding() {
        String token = AppealTokens.generate();
        assertEquals(43, token.length());
        assertTrue(token.matches("[A-Za-z0-9_-]+"));
        assertEquals(32, Base64.getUrlDecoder().decode(token).length);
        assertNotEquals(token, AppealTokens.generate());
    }

    @Test
    void hashIsSha256OfTheToken() {
        // SHA-256("abc")
        byte[] expected = java.util.HexFormat.of()
                .parseHex("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertArrayEquals(expected, AppealTokens.hash("abc"));
    }
}
