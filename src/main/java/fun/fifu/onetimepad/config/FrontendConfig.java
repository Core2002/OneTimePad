package fun.fifu.onetimepad.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 内置前端页面配置：仅在 onetimepad.frontend.enabled=true 时注册，
 * 默认关闭，未开启时不会暴露任何前端静态资源。
 */
@Configuration
@ConditionalOnProperty(name = "onetimepad.frontend.enabled", havingValue = "true")
public class FrontendConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/ui/**")
                .addResourceLocations("classpath:/web/");
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("forward:/ui/index.html");
        registry.addViewController("/ui").setViewName("redirect:/ui/index.html");
    }
}
