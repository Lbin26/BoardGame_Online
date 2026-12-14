package org.dromara.web.controller;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.http.Method;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.dromara.web.listener.DesignServerRunner;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 辅助设计服务反向代理。
 *
 * <p>前端只连后端一个端口：{@code /design-api/**} 由本控制器透传到内部 Node 设计服务
 * （默认 127.0.0.1:8090），状态码、Content-Type 与响应体原样回传。设计服务由
 * {@link org.dromara.web.listener.DesignServerRunner} 在后端启动时自动拉起。
 *
 * <p>转发超时 35s，覆盖模拟 worker 的 15s 墙钟预算与前端 30s 请求超时。
 */
@Slf4j
@RestController
@RequestMapping("/design-api")
public class DicegoDesignProxyController {

    @Value("${dicego.design.port:8090}")
    private int port;

    @Autowired(required = false)
    private DesignServerRunner designServerRunner;

    /** 转发超时（毫秒）：大于前端 30s 与 worker 15s 预算 */
    private static final int TIMEOUT_MS = 35000;

    @RequestMapping("/**")
    public void proxy(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String uri = request.getRequestURI();
        String target = "http://127.0.0.1:" + port + uri;
        String query = request.getQueryString();
        if (query != null && !query.isEmpty()) {
            target += "?" + query;
        }

        Method method = Method.valueOf(request.getMethod().toUpperCase());
        HttpRequest forward = HttpRequest.of(target).method(method).timeout(TIMEOUT_MS);

        // 透传请求头（跳过 hop-by-hop 与 host，避免目标拒收）
        java.util.Enumeration<String> names = request.getHeaderNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (skipHeader(name)) continue;
            forward.header(name, request.getHeader(name));
        }

        // 透传请求体（POST/PUT/PATCH）
        byte[] body = request.getInputStream().readAllBytes();
        if (body.length > 0) {
            forward.body(body);
        }

        HttpResponse resp = null;
        try {
            resp = forward.execute();
        } catch (Exception e) {
            // 首次连接失败：尝试自愈拉起设计服务后再转发一次
            log.warn("辅助设计服务未就绪，尝试拉起: {}", e.getMessage());
            if (designServerRunner != null && designServerRunner.ensureStarted()) {
                try {
                    HttpRequest retryReq = HttpRequest.of(target).method(method).timeout(TIMEOUT_MS);
                    String contentType = request.getContentType();
                    if (contentType != null) retryReq.header("Content-Type", contentType);
                    if (body.length > 0) retryReq.body(body);
                    resp = retryReq.execute();
                } catch (Exception retry) {
                    log.warn("辅助设计服务重试失败: {}", retry.getMessage());
                }
            }
        }
        if (resp == null) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json;charset=UTF-8");
            String msg = "{\"error\":\"辅助设计服务不可用，请确认后端启动日志中的 design-server 状态\"}";
            response.getOutputStream().write(msg.getBytes(StandardCharsets.UTF_8));
            return;
        }
        try {
            response.setStatus(resp.getStatus());
            String contentType = resp.header("Content-Type");
            if (contentType != null) {
                response.setContentType(contentType);
            }
            byte[] bytes = resp.bodyBytes();
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
        } finally {
            resp.close();
        }
    }

    /** 不转发的 hop-by-hop / 连接相关请求头 */
    private static boolean skipHeader(String name) {
        String lower = name.toLowerCase();
        return lower.equals("host") || lower.equals("connection")
            || lower.equals("content-length") || lower.equals("transfer-encoding")
            || lower.equals("upgrade") || lower.equals("proxy-authenticate")
            || lower.equals("proxy-authorization") || lower.equals("te")
            || lower.equals("trailer") || lower.equals("keep-alive");
    }
}
