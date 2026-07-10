package com.voicethink.api.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.voicethink.api.config.ApiConfig;
import com.voicethink.api.model.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Token认证拦截器
 */
@Slf4j
@Component
public class TokenInterceptor implements HandlerInterceptor {

    @Autowired
    private ApiConfig apiConfig;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
            @NonNull Object handler) throws Exception {
        // 获取请求头中的token
        String token = request.getHeader("X-API-Token");

        // 如果没有token，尝试从Authorization header中获取
        if (!StringUtils.hasText(token)) {
            String authHeader = request.getHeader("Authorization");
            if (StringUtils.hasText(authHeader) && authHeader.startsWith("Bearer ")) {
                token = authHeader.substring(7);
            }
        }

        // 验证token
        String configuredToken = apiConfig.getToken();
        if (!StringUtils.hasText(configuredToken)) {
            log.warn("API Token未配置，跳过认证");
            return true;
        }

        if (!StringUtils.hasText(token) || !configuredToken.equals(token)) {
            log.warn("Token认证失败: request URI={}, token provided={}", request.getRequestURI(),
                    StringUtils.hasText(token) ? "yes" : "no");
            handleUnauthorized(response);
            return false;
        }

        log.debug("Token认证成功: request URI={}", request.getRequestURI());
        return true;
    }

    private void handleUnauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        ApiResponse<Object> errorResponse = ApiResponse.error(401, "Token认证失败，请提供有效的X-API-Token");

        ObjectMapper objectMapper = new ObjectMapper();
        String json = objectMapper.writeValueAsString(errorResponse);
        response.getWriter().write(json);
        response.getWriter().flush();
    }
}
