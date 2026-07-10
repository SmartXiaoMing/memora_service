package com.voicethink.api.config;

import com.xiaomi.passport.sdk.filter.SSOWebRequiredFilterV2;
import com.xiaomi.passport.sdk.servlet.STSServlet;
import org.apache.tomcat.util.http.LegacyCookieProcessor;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.servlet.Servlet;
import javax.servlet.Filter;

/**
 * 小米Passport自动配置类
 * 配置SSO登录验证和STS回调处理
 * 
 * 注意：由于PassportSDK使用javax.servlet API，而Spring Boot 3使用jakarta.servlet，
 * 这里提供配置示例，实际使用时需要适配或使用兼容层
 */
@Configuration
public class PassportAutoConfiguration {

    /**
     * 注册Passport STS Servlet
     * 用于处理SSO回调
     * 
     * 注意：由于API兼容性问题，这里提供配置示例
     * 实际使用时需要处理javax.servlet到jakarta.servlet的兼容性
     */
    @Bean
    public ServletRegistrationBean<Servlet> registerPassportSts() {
        return new ServletRegistrationBean<>((Servlet) new STSServlet(), "/sts");
    }

    /**
     * 注册SSO登录验证过滤器
     * 用于验证用户登录状态
     * 
     * 注意：由于API兼容性问题，这里提供配置示例
     * 实际使用时需要处理javax.servlet到jakarta.servlet的兼容性
     */
    @Bean
    public FilterRegistrationBean<Filter> ssoWebRequiredFilterV2Filter() {
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
        registration.setName("PassportWebFilter");
        // 需要验证登录态的path
        registration.addUrlPatterns("/api/*");
        SSOWebRequiredFilterV2 webFilterV2 = new SSOWebRequiredFilterV2();
        // 排除不需要验证登录态的path(根据实际情况设置)
        // 通过正则匹配来排除
        webFilterV2.setExcludePatterns(".*/(sts)$");
        registration.setFilter((Filter) webFilterV2);
        return registration;
    }

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> cookieProcessorCustomizer() {
        LegacyCookieProcessor legacyCookieProcessor = new LegacyCookieProcessor();
        legacyCookieProcessor.setAllowEqualsInValue(true);
        return (factory) -> factory.addContextCustomizers(
                (context) -> context.setCookieProcessor(legacyCookieProcessor));

    }
}
