package com.campus.order.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campus.order.entity.Account;
import com.campus.order.entity.User;
import com.campus.order.repository.AccountRepository;
import com.campus.order.repository.UserRepository;
import com.campus.order.security.PasswordUtil;
import com.campus.order.web.ApiException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 注册登录与令牌校验（HMAC-SHA256 签名令牌）
 */
@Service
public class AuthService {

    private static final Pattern UID_PATTERN = Pattern.compile("\"uid\"\\s*:\\s*(\\d+)");
    private static final Pattern ROLE_PATTERN = Pattern.compile("\"role\"\\s*:\\s*\"([A-Z_]+)\"");
    private static final Pattern EXP_PATTERN = Pattern.compile("\"exp\"\\s*:\\s*(\\d+)");
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final String secret;
    private final long expireSeconds;

    public AuthService(UserRepository userRepository,
                       AccountRepository accountRepository,
                       @Value("${auth.jwt-secret:campus-order-demo-secret-please-change}") String secret,
                       @Value("${auth.token-days:7}") long tokenDays) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.secret = secret;
        this.expireSeconds = tokenDays * 24 * 3600;
    }

    @Transactional
    public Map<String, Object> register(String username, String password, String nickname, String studentNo) {
        String name = username == null ? "" : username.trim();
        if (name.length() < 3 || name.length() > 20) {
            throw new ApiException(400, "用户名需为 3~20 个字符");
        }
        if (password == null || password.length() < 6) {
            throw new ApiException(400, "密码至少 6 位");
        }
        if (userRepository.existsByUsername(name)) {
            throw new ApiException(400, "用户名已存在");
        }

        User user = new User();
        user.setUsername(name);
        user.setPasswordHash(PasswordUtil.hash(password));
        user.setNickname(nickname == null || nickname.isBlank() ? name : nickname.trim());
        user.setStudentNo(studentNo == null ? null : studentNo.trim());
        user.setRole("CUSTOMER");
        userRepository.save(user);

        Account account = new Account();
        account.setId(System.currentTimeMillis() * 1000 + ThreadLocalRandom.current().nextInt(1000));
        account.setUserId(user.getId());
        account.setBalance(100);
        account.setCampusCard(200);
        account.setPoints(0);
        accountRepository.save(account);

        return session(user);
    }

    public Map<String, Object> login(String username, String password) {
        String name = username == null ? "" : username.trim();
        User user = userRepository.findByUsername(name)
                .orElseThrow(() -> new ApiException(401, "用户名或密码错误"));
        if (!PasswordUtil.matches(password == null ? "" : password, user.getPasswordHash())) {
            throw new ApiException(401, "用户名或密码错误");
        }
        return session(user);
    }

    public Map<String, Object> session(User user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("token", issueToken(user));
        body.put("user", userView(user));
        return body;
    }

    public Long optionalUserId(HttpServletRequest request) {
        String token = readToken(request);
        if (token == null) {
            return null;
        }
        Long userId = verifyToken(token);
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId).map(User::getId).orElse(null);
    }

    public User requireUser(HttpServletRequest request) {
        Long userId = optionalUserId(request);
        if (userId == null) {
            throw new ApiException(401, "请先登录");
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(401, "登录已失效，请重新登录"));
    }

    public User requireAdmin(HttpServletRequest request) {
        User user = requireUser(request);
        if (!"ADMIN".equals(user.getRole())) {
            throw new ApiException(403, "需要商家权限");
        }
        return user;
    }

    public Map<String, Object> userView(User user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", user.getId());
        body.put("username", user.getUsername());
        body.put("nickname", user.getNickname());
        body.put("phone", user.getPhone());
        body.put("studentNo", user.getStudentNo());
        body.put("role", user.getRole());
        return body;
    }

    public Map<String, Object> accountView(Long userId) {
        Account account = accountRepository.findByUserId(userId).orElseGet(() -> {
            Account created = new Account();
            created.setId(System.currentTimeMillis() * 1000 + ThreadLocalRandom.current().nextInt(1000));
            created.setUserId(userId);
            created.setBalance(100);
            created.setCampusCard(200);
            created.setPoints(0);
            return accountRepository.save(created);
        });
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("balance", account.getBalance());
        body.put("campusCard", account.getCampusCard());
        body.put("points", account.getPoints());
        return body;
    }

    public Optional<User> findById(Long id) {
        return userRepository.findById(id);
    }

    private String issueToken(User user) {
        String header = ENCODER.encodeToString(
                "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        long exp = Instant.now().getEpochSecond() + expireSeconds;
        String payloadJson = "{\"uid\":" + user.getId() + ",\"role\":\"" + user.getRole() + "\",\"exp\":" + exp + "}";
        String payload = ENCODER.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signature = ENCODER.encodeToString(hmac(header + "." + payload));
        return header + "." + payload + "." + signature;
    }

    private Long verifyToken(String token) {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        String expected = ENCODER.encodeToString(hmac(parts[0] + "." + parts[1]));
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        try {
            String payload = new String(DECODER.decode(parts[1]), StandardCharsets.UTF_8);
            Matcher expMatcher = EXP_PATTERN.matcher(payload);
            if (!expMatcher.find() || Long.parseLong(expMatcher.group(1)) < Instant.now().getEpochSecond()) {
                return null;
            }
            Matcher uidMatcher = UID_PATTERN.matcher(payload);
            Matcher roleMatcher = ROLE_PATTERN.matcher(payload);
            if (!uidMatcher.find() || !roleMatcher.find()) {
                return null;
            }
            return Long.parseLong(uidMatcher.group(1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private byte[] hmac(String content) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("令牌签名失败", e);
        }
    }

    private String readToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return null;
        }
        String token = header.substring(7).trim();
        return token.isEmpty() ? null : token;
    }
}
