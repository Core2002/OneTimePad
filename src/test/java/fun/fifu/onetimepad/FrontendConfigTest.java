package fun.fifu.onetimepad;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内置前端默认关闭：未开启 frontend.enabled 时首页与静态资源均不可访问。
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration," +
                "org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration"
})
class FrontendConfigTest {
    @Autowired
    WebApplicationContext context;
    @MockBean
    MongoTemplate mongoTemplate;

    @Test
    void frontendIsDisabledByDefault() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        assertEquals(404, mockMvc.perform(MockMvcRequestBuilders.get("/")).andReturn().getResponse().getStatus());
        assertEquals(404, mockMvc.perform(MockMvcRequestBuilders.get("/ui/index.html")).andReturn().getResponse().getStatus());
        assertEquals(404, mockMvc.perform(MockMvcRequestBuilders.get("/ui/app.js")).andReturn().getResponse().getStatus());
        assertEquals(404, mockMvc.perform(MockMvcRequestBuilders.get("/ui/app.css")).andReturn().getResponse().getStatus());
    }
}
