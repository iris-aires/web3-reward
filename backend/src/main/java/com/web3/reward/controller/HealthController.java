package com.web3.reward.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 提供独立于数据库和区块链节点的 HTTP 存活探针。
 *
 * <p>适合在本地联调时先确认 Spring Boot 能处理请求，再用链上查询接口检查 Anvil 连接。
 */
@RestController
public class HealthController {
    /**
     * 处理 {@code GET /api/health}，确认当前 Spring Boot 实例能返回 HTTP 响应。
     *
     * @return 固定的 {@code {"status":"UP"}}，表示应用的 HTTP 接口可用
     */
    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }
}
