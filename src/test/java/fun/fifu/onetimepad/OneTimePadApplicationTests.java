package fun.fifu.onetimepad;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import fun.fifu.onetimepad.collection.FullBinaryTree;
import fun.fifu.onetimepad.pojo.PadUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 接口层集成测试：排除 MongoDB 自动配置并 Mock MongoTemplate，测试过程不访问数据库。
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration," +
                "org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration",
        "onetimepad.persistence.enabled=true"
})
class OneTimePadApplicationTests {
    @Autowired
    WebApplicationContext context;
    @MockBean
    MongoTemplate mongoTemplate;
    public static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    @Test
    void fullBinaryTreeTest() {
        FullBinaryTree<Integer> tree = new FullBinaryTree<>(4);
        assertArrayEquals(new int[]{8, 9, 10, 11, 12, 13, 14, 15}, tree.getLayerIndex(4));
    }

    @Test
    void encryptionAndDecryptionTest() throws Exception {
        String plainText = "小白最帅";
        String key = encryption(plainText, 16);
        String decrypted = decryption(key);
        assertEquals(plainText, decrypted);
        verify(mongoTemplate, times(1)).insert(any(PadUnit.class));
    }

    String encryption(String plainText, Integer groupNumber) throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/api/encryption")
                .param("plainText", plainText)
                .param("groupNumber", groupNumber.toString())
        ).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        var jsonText = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        var json = gson.fromJson(jsonText, JsonObject.class);
        return json.get("keyGroupText").getAsString();
    }

    String decryption(String hexKeyGroupJson) throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/api/decryption")
                .param("hexKeyGroupJson", hexKeyGroupJson)
        ).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
