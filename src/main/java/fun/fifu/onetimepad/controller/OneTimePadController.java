package fun.fifu.onetimepad.controller;

import cn.hutool.core.util.HexUtil;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import fun.fifu.onetimepad.collection.FullBinaryTree;
import fun.fifu.onetimepad.pojo.PadUnit;
import io.vavr.Tuple;
import io.vavr.Tuple2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
public class OneTimePadController {
    static SecureRandom secureRandom = new SecureRandom(SecureRandom.getSeed(4096));

    public static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    /**
     * 明文封装格式：魔数 "OTP1" + 明文 + SHA-256(明文)。
     * 解密还原后据此校验密钥组是否匹配、数据是否完整。
     */
    private static final byte[] ENVELOPE_MAGIC = {'O', 'T', 'P', '1'};
    private static final int CHECKSUM_LENGTH = 32;
    private static final int ENVELOPE_OVERHEAD = ENVELOPE_MAGIC.length + CHECKSUM_LENGTH;
    private static final Pattern HEX_PATTERN = Pattern.compile("[0-9a-fA-F]+");
    private static final String INVALID_KEY_GROUP_MESSAGE = "密钥组无效：密钥组不匹配或数据已损坏";

    /**
     * 懒加载注入：仅在开启持久化并真正写入时才触发 MongoTemplate/MongoClient 初始化，
     * 默认关闭持久化时不会连接 MongoDB。
     */
    @Lazy
    @Resource
    private MongoTemplate mongoTemplate;

    /**
     * 是否将明文与全部分额持久化到 MongoDB，默认关闭。
     */
    @Value("${onetimepad.persistence.enabled:false}")
    private boolean persistenceEnabled = false;

    @PostMapping("/api/encryption")
    public PadUnit encryptionApi(String plainText, Integer groupNumber) {
        validateGroupNumber(groupNumber);
        if (plainText == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "plainText 不能为空");
        }
        byte[][] encryption = encryption(plainText, groupNumber);
        PadUnit padUnit = new PadUnit();
        padUnit.setEncryptionType("一次一密");
        padUnit.setPlaintext(plainText);
        padUnit.setKeyGroup(encryption);
        padUnit.setKeyGroupText(arrayToJsonArray(encryption));
        if (persistenceEnabled) {
            mongoTemplate.insert(padUnit);
        }
        return padUnit;
    }

    @PostMapping("/api/decryption")
    public String decryptionApi(String hexKeyGroupJson) {
        byte[][] keys = parseKeyGroup(hexKeyGroupJson);
        try {
            return new String(decryption(keys), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleResponseStatusException(ResponseStatusException e) {
        String message = e.getReason() == null ? e.getStatus().getReasonPhrase() : e.getReason();
        return ResponseEntity.status(e.getStatus()).body(Map.of("error", message));
    }

    private static void validateGroupNumber(Integer groupNumber) {
        if (groupNumber == null || groupNumber < 2 || (groupNumber & (groupNumber - 1)) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "groupNumber 必须为 2 的幂且不小于 2");
        }
    }

    /**
     * 解析并校验 hexKeyGroupJson：合法 JSON 数组、份数为不小于 2 的 2 的幂、每项为十六进制串且分额等长。
     */
    private byte[][] parseKeyGroup(String hexKeyGroupJson) {
        if (hexKeyGroupJson == null || hexKeyGroupJson.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "hexKeyGroupJson 不能为空");
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(hexKeyGroupJson);
        } catch (JsonParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "hexKeyGroupJson 不是合法的 JSON");
        }
        if (!root.isJsonArray()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "hexKeyGroupJson 必须为 JSON 数组");
        }
        JsonArray keyArray = root.getAsJsonArray();
        int groupSize = keyArray.size();
        if (groupSize < 2 || (groupSize & (groupSize - 1)) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密钥组份数必须为 2 的幂且不小于 2");
        }
        byte[][] keys = new byte[groupSize][];
        for (int i = 0; i < groupSize; i++) {
            JsonElement item = keyArray.get(i);
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密钥组第 " + (i + 1) + " 项必须为十六进制字符串");
            }
            String hex = item.getAsString();
            if (!HEX_PATTERN.matcher(hex).matches() || (hex.length() & 1) != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密钥组第 " + (i + 1) + " 项不是合法的十六进制字符串");
            }
            keys[i] = HexUtil.decodeHex(hex);
        }
        int shareLength = keys[0].length;
        for (int i = 1; i < groupSize; i++) {
            if (keys[i].length != shareLength) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密钥组分额长度不一致");
            }
        }
        return keys;
    }

    /**
     * 将一个明文使用一次一密加密成两个密钥
     *
     * @param plainText 明文
     * @return 密钥组
     */
    public Tuple2<byte[], byte[]> encryption(byte[] plainText) {
        byte[] bytes_key0 = secureRandom.generateSeed(plainText.length);
        byte[] bytes_key1 = new byte[bytes_key0.length];
        for (int i = 0; i < bytes_key0.length; i++) bytes_key1[i] = (byte) (plainText[i] ^ bytes_key0[i]);
        return Tuple.of(bytes_key0, bytes_key1);
    }

    private Tuple2<byte[], byte[]> encryption(String plainText) {
        return encryption(plainText.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 将一个明文使用一次一密加密成groupNumber个密钥
     *
     * @param plainText   明文
     * @param groupNumber 密钥组数，必须为不小于 2 的 2 的幂
     * @return 密钥组
     */
    public byte[][] encryption(String plainText, int groupNumber) {
        validateGroupNumber(groupNumber);
        // 假定 groupNumber = 8
        byte[][] keys = new byte[groupNumber][];
        // 画颗树
        FullBinaryTree<byte[]> tree = new FullBinaryTree<>(FullBinaryTree.getLayer(groupNumber));
        // 置入封装后的明文到根节点
        tree.getPojo(1).setValue(wrapPlaintext(plainText.getBytes(StandardCharsets.UTF_8)));
        // 加密
        for (int p = 1; p <= tree.getNodeTotal(tree.getLayerTotal() - 1); p++) {
            Tuple2<byte[], byte[]> layer2 = encryption(tree.getPojo(p).getValue());
            tree.getLeftDaughter(p).setValue(layer2._1);
            tree.getRightDaughter(p).setValue(layer2._2);
        }
        // 封装密钥
        int[] layerIndex = tree.getLayerIndex(tree.getLayerTotal());
        for (int i = 0; i < layerIndex.length; i++) {
            keys[i] = tree.getPojo(layerIndex[i]).getValue();
        }
        return keys;
    }


    /**
     * 将密钥组解密成一个明文
     *
     * @param bytes_key 密钥组
     * @return 明文
     */
    public byte[] decryption(byte[][] bytes_key) {
        if (bytes_key == null || bytes_key.length < 2 || (bytes_key.length & (bytes_key.length - 1)) != 0) {
            throw new IllegalArgumentException("密钥组份数必须为 2 的幂且不小于 2");
        }
        int shareLength = bytes_key[0] == null ? -1 : bytes_key[0].length;
        if (shareLength <= 0) {
            throw new IllegalArgumentException("密钥组分额不能为空");
        }
        for (int i = 1; i < bytes_key.length; i++) {
            if (bytes_key[i] == null || bytes_key[i].length == 0) {
                throw new IllegalArgumentException("密钥组分额不能为空");
            }
            if (bytes_key[i].length != shareLength) {
                throw new IllegalArgumentException("密钥组分额长度不一致");
            }
        }
        // 假定 bytes_key.length = 8
        byte[] plain;
        // 画颗树
        FullBinaryTree<byte[]> tree = new FullBinaryTree<>(FullBinaryTree.getLayer(bytes_key.length));
        // 把密钥组装在到树底
        for (int i = 0; i < bytes_key.length; i++) {
            tree.getPojo(bytes_key.length + i).setValue(bytes_key[i]);
        }
        // 解密
        for (int l = FullBinaryTree.getLayer(bytes_key.length); l > 1; l--) {
            int[] layerIndex = tree.getLayerIndex(l);
            for (int index : layerIndex) {
                FullBinaryTree.Pojo<byte[]> pojo = tree.getPojo(index);
                if (tree.isLeft(pojo.getIndex())) {
                    tree.getFather(pojo.getIndex()).setValue(pojo.getValue());
                } else {
                    tree.getFather(pojo.getIndex()).setValue(decryption(new Tuple2<>(tree.getFather(pojo.getIndex()).getValue(), pojo.getValue())));
                }
            }
        }
        // 取明文并校验完整性
        plain = unwrapPlaintext(tree.getPojo(1).getValue());
        return plain;
    }

    /**
     * 将密钥组解密成一个明文
     *
     * @param bytes_key 密钥组
     * @return 明文
     */
    public byte[] decryption(Tuple2<byte[], byte[]> bytes_key) {
        byte[] plain = new byte[bytes_key._1().length];
        for (int i = 0; i < plain.length; i++) plain[i] = (byte) (bytes_key._1()[i] ^ bytes_key._2()[i]);
        return plain;
    }

    private static byte[] wrapPlaintext(byte[] plainText) {
        byte[] envelope = new byte[ENVELOPE_OVERHEAD + plainText.length];
        System.arraycopy(ENVELOPE_MAGIC, 0, envelope, 0, ENVELOPE_MAGIC.length);
        System.arraycopy(plainText, 0, envelope, ENVELOPE_MAGIC.length, plainText.length);
        System.arraycopy(sha256(plainText), 0, envelope, ENVELOPE_MAGIC.length + plainText.length, CHECKSUM_LENGTH);
        return envelope;
    }

    private static byte[] unwrapPlaintext(byte[] envelope) {
        if (envelope == null || envelope.length < ENVELOPE_OVERHEAD) {
            throw new IllegalArgumentException(INVALID_KEY_GROUP_MESSAGE);
        }
        for (int i = 0; i < ENVELOPE_MAGIC.length; i++) {
            if (envelope[i] != ENVELOPE_MAGIC[i]) {
                throw new IllegalArgumentException(INVALID_KEY_GROUP_MESSAGE);
            }
        }
        byte[] plainText = Arrays.copyOfRange(envelope, ENVELOPE_MAGIC.length, envelope.length - CHECKSUM_LENGTH);
        byte[] actualChecksum = Arrays.copyOfRange(envelope, envelope.length - CHECKSUM_LENGTH, envelope.length);
        if (!MessageDigest.isEqual(sha256(plainText), actualChecksum)) {
            throw new IllegalArgumentException(INVALID_KEY_GROUP_MESSAGE);
        }
        return plainText;
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", e);
        }
    }

    public String arrayToJsonArray(byte[][] bytes) {
        var jsonArray = new JsonArray();
        for (byte[] aByte : bytes) jsonArray.add(HexUtil.encodeHexStr(aByte));
        return gson.toJson(jsonArray);
    }

}
