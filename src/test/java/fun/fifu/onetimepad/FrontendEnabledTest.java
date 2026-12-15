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
 * 开启 onetimepad.frontend.enabled=true 后，首页与静态资源随单体应用一同提供，且不影响接口。
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration," +
                "org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration",
        "onetimepad.frontend.enabled=true"
})
class FrontendEnabledTest {
    @Autowired
    WebApplicationContext context;
    @MockBean
    MongoTemplate mongoTemplate;

    @Test
    void frontendIsServedWhenEnabled() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

        MvcResult root = mockMvc.perform(MockMvcRequestBuilders.get("/")).andReturn();
        assertEquals(200, root.getResponse().getStatus());
        assertEquals("/ui/index.html", root.getResponse().getForwardedUrl());

        MvcResult index = mockMvc.perform(MockMvcRequestBuilders.get("/ui/index.html")).andReturn();
        assertEquals(200, index.getResponse().getStatus());
        String html = index.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("OneTimePad"));
        assertTrue(html.contains("/ui/app.css"));
        assertTrue(html.contains("/ui/app.js"));

        MvcResult css = mockMvc.perform(MockMvcRequestBuilders.get("/ui/app.css")).andReturn();
        assertEquals(200, css.getResponse().getStatus());
        assertTrue(css.getResponse().getContentAsString(StandardCharsets.UTF_8).length() > 0);

        MvcResult js = mockMvc.perform(MockMvcRequestBuilders.get("/ui/app.js")).andReturn();
        assertEquals(200, js.getResponse().getStatus());
        String script = js.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(script.contains("/api/encryption"));
        assertTrue(script.contains("/api/decryption"));

        MvcResult api = mockMvc.perform(MockMvcRequestBuilders.post("/api/encryption")
                .param("plainText", "frontend enabled")
                .param("groupNumber", "4")).andReturn();
        assertEquals(200, api.getResponse().getStatus());
    }
}
