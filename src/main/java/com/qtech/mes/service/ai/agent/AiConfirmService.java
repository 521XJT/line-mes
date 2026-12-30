package com.qtech.mes.service.ai.agent;

import lombok.Data;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 写操作的二次确认：模型提出动作 → 服务端签发一次性令牌 → 用户点确认 → 才真正执行。
 *
 * 令牌 10 分钟过期、只能使用一次、只能由签发人使用；前端拿不到令牌就无法执行，
 * 模型也无法"自己确认"自己的动作。
 */
@Service
public class AiConfirmService {

    private static final long TTL_MILLIS = 10 * 60 * 1000L;
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();

    @Data
    public static class Pending {
        private String token;
        private String capability;
        private String label;
        private String level;
        private Map<String, Object> args;
        private String summary;
        private Long userId;
        private String username;
        private String realName;
        private String role;
        private String question;
        private LocalDateTime createdAt;
        private LocalDateTime expiresAt;
    }

    public Pending issue(Pending p) {
        sweep();
        p.setToken(newToken());
        p.setCreatedAt(LocalDateTime.now());
        p.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        pending.put(p.getToken(), p);
        return p;
    }

    public Pending get(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        Pending p = pending.get(token.trim().toUpperCase());
        if (p == null) {
            return null;
        }
        if (p.getExpiresAt().isBefore(LocalDateTime.now())) {
            pending.remove(p.getToken());
            return null;
        }
        return p;
    }

    public void remove(String token) {
        if (token != null) {
            pending.remove(token.trim().toUpperCase());
        }
    }

    private void sweep() {
        LocalDateTime now = LocalDateTime.now();
        pending.entrySet().removeIf(e -> e.getValue().getExpiresAt().isBefore(now));
    }

    private String newToken() {
        StringBuilder sb = new StringBuilder("CF-");
        for (int i = 0; i < 6; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    public long ttlSeconds() {
        return TTL_MILLIS / 1000;
    }
}
