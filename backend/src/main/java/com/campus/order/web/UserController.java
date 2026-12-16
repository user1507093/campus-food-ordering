package com.campus.order.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.User;
import com.campus.order.repository.UserRepository;
import com.campus.order.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 个人资料
 */
@RestController
@RequestMapping("/api/profile")
public class UserController {

    private final AuthService authService;
    private final UserRepository userRepository;

    public UserController(AuthService authService, UserRepository userRepository) {
        this.authService = authService;
        this.userRepository = userRepository;
    }

    public record ProfileRequest(String nickname, String phone, String studentNo) {
    }

    @GetMapping
    public Map<String, Object> profile(HttpServletRequest request) {
        User user = authService.requireUser(request);
        return view(user);
    }

    @PutMapping
    public Map<String, Object> update(HttpServletRequest request, @RequestBody ProfileRequest body) {
        User user = authService.requireUser(request);
        if (body.nickname() != null) {
            String nickname = body.nickname().trim();
            if (nickname.length() > 50) {
                throw new ApiException(400, "昵称不能超过 50 个字符");
            }
            user.setNickname(nickname.isEmpty() ? user.getUsername() : nickname);
        }
        if (body.phone() != null) {
            String phone = body.phone().trim();
            if (phone.length() > 20) {
                throw new ApiException(400, "手机号格式不正确");
            }
            user.setPhone(phone);
        }
        if (body.studentNo() != null) {
            String studentNo = body.studentNo().trim();
            if (studentNo.length() > 30) {
                throw new ApiException(400, "学号不能超过 30 个字符");
            }
            user.setStudentNo(studentNo);
        }
        User saved = userRepository.save(user);
        return view(saved);
    }

    private Map<String, Object> view(User user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("user", authService.userView(user));
        body.put("account", authService.accountView(user.getId()));
        return body;
    }
}
