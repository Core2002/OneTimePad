package fun.fifu.onetimepad.controller;

import cn.hutool.core.util.HexUtil;
import fun.fifu.onetimepad.pojo.PadUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 不依赖 Spring 容器与 MongoDB，直接验证算法与参数校验逻辑。
 */
class OneTimePadControllerTest {
    private static final int ENVELOPE_OVERHEAD = 36;
    private final OneTimePadController controller = new OneTimePadController();

    @Test
    void encryptionAndDecryptionRoundTrip() {
        String plainText = "小白最帅 Hello, OneTimePad";
        for (int groupNumber : new int[]{2, 4, 8, 16}) {
            byte[][] keys = controller.encryption(plainText, groupNumber);
            assertEquals(groupNumber, keys.length);
            int expectedLength = plainText.getBytes(StandardCharsets.UTF_8).length + ENVELOPE_OVERHEAD;
            for (byte[] key : keys) {
                assertEquals(expectedLength, key.length);
            }
            String decrypted = controller.decryptionApi(controller.arrayToJsonArray(keys));
            assertEquals(plainText, decrypted);
        }
    }

    @Test
    void encryptionDoesNotPersistByDefault() {
        // mongoTemplate 未注入；若默认开启持久化，此处会因调用 insert 而抛出空指针异常
        PadUnit padUnit = controller.encryptionApi("no persistence by default", 4);
        assertNotNull(padUnit.getKeyGroupText());
        assertEquals("no persistence by default", controller.decryptionApi(padUnit.getKeyGroupText()));
    }

    @Test
    void emptyPlainTextRoundTrip() {
        byte[][] keys = controller.encryption("", 4);
        assertEquals("", controller.decryptionApi(controller.arrayToJsonArray(keys)));
    }

    @Test
    void tamperedShareIsRejected() {
        byte[][] keys = controller.encryption("tamper test", 4);
        keys[0][0] ^= 0x01;
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.decryptionApi(controller.arrayToJsonArray(keys)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertTrue(ex.getReason().contains("密钥组无效"));
    }

    @Test
    void mixedShareGroupsAreRejected() {
        byte[][] keysA = controller.encryption("message A", 4);
        byte[][] keysB = controller.encryption("message B", 4);
        byte[][] mixed = {keysA[0], keysA[1], keysB[2], keysB[3]};
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.decryptionApi(controller.arrayToJsonArray(mixed)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertTrue(ex.getReason().contains("密钥组无效"));
    }

    @Test
    void invalidGroupSizeIsRejected() {
        byte[][] keys = controller.encryption("msg", 4);
        String hex = HexUtil.encodeHexStr(keys[0]);
        String[] invalidArrays = {
                "[]",
                "[\"" + hex + "\"]",
                "[\"" + hex + "\",\"" + hex + "\",\"" + hex + "\"]",
                "[\"" + hex + "\",\"" + hex + "\",\"" + hex + "\",\"" + hex + "\",\"" + hex + "\"]"
        };
        for (String json : invalidArrays) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> controller.decryptionApi(json), json);
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
            assertTrue(ex.getReason().contains("2 的幂"));
        }
    }

    @Test
    void malformedKeyGroupJsonIsRejected() {
        String hex = HexUtil.encodeHexStr(controller.encryption("msg", 2)[0]);
        String oddHex = hex.substring(0, hex.length() - 1);
        String[] malformed = {
                null,
                "",
                "not json",
                "{\"a\":1}",
                "[\"zzzz\",\"zzzz\"]",
                "[\"" + hex + "\", 123]",
                "[\"" + hex + "\", \"\"]",
                "[\"" + oddHex + "\",\"" + oddHex + "\"]",
                "[\"" + hex + "\",\"" + hex + hex + "\"]"
        };
        for (String json : malformed) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> controller.decryptionApi(json), String.valueOf(json));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        }
    }

    @Test
    void decryptionMethodValidatesShapeAndIntegrity() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.decryption(new byte[][]{{1, 2}}));
        assertThrows(IllegalArgumentException.class,
                () -> controller.decryption(new byte[][]{{1, 2}, {1, 2, 3}}));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> controller.decryption(new byte[][]{new byte[ENVELOPE_OVERHEAD], new byte[ENVELOPE_OVERHEAD]}));
        assertTrue(ex.getMessage().contains("密钥组无效"));
    }

    @Test
    void invalidGroupNumberIsRejectedOnEncryption() {
        for (Integer groupNumber : new Integer[]{null, 0, 1, 3, 6, -4}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> controller.encryptionApi("msg", groupNumber));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
            assertTrue(ex.getReason().contains("2 的幂"));
        }
    }

    @Test
    void nullPlainTextIsRejected() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.encryptionApi(null, 4));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertTrue(ex.getReason().contains("plainText"));
    }
}
