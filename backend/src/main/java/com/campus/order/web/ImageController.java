package com.campus.order.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.campus.order.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 商家菜品图片上传（保存到本地 uploads/，通过 /uploads/** 访问）
 */
@RestController
@RequestMapping("/api/admin/uploads")
public class ImageController {

    private static final long MAX_SIZE = 5 * 1024 * 1024;

    private final AuthService authService;
    private final String uploadDir;

    public ImageController(AuthService authService,
                           @Value("${app.upload-dir:uploads}") String uploadDir) {
        this.authService = authService;
        this.uploadDir = uploadDir;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> upload(HttpServletRequest request,
                                      @RequestParam("file") MultipartFile file) throws IOException {
        authService.requireAdmin(request);
        if (file == null || file.isEmpty()) {
            throw new ApiException(400, "请选择图片");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new ApiException(400, "图片不能超过 5MB");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new ApiException(400, "只能上传图片");
        }

        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String extension = "";
        int dot = original.lastIndexOf('.');
        if (dot >= 0) {
            extension = original.substring(dot + 1).toLowerCase();
        }
        if (!extension.matches("jpg|jpeg|png|webp|gif")) {
            throw new ApiException(400, "图片格式仅支持 jpg/png/webp/gif");
        }

        String filename = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        Path directory = Paths.get(uploadDir).toAbsolutePath().normalize();
        Files.createDirectories(directory);
        Path target = directory.resolve(filename).normalize();
        if (!target.startsWith(directory)) {
            throw new ApiException(400, "文件名不合法");
        }
        file.transferTo(target.toFile());
        return Map.of("url", "/uploads/" + filename);
    }
}
