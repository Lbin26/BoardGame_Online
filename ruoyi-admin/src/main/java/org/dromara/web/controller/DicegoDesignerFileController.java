package org.dromara.web.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.system.domain.SysOss;
import org.dromara.system.mapper.SysOssMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Set;

/**
 * 桌游作品附件上传/下载。
 *
 * <p>与 DicegoAvatarController 同样的本地存储方案（项目未配置 MinIO/S3）：
 * 文件写到本地目录 + sys_oss 记录；投稿时把返回的 ossId 写入 designer_submission.file_oss_id。
 * 附件可能含未公开的设计稿，下载接口保留登录校验（不像头像那样 @SaIgnore）。</p>
 *
 * @author dicego
 */
@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/designer-file")
public class DicegoDesignerFileController {

    /** 单文件上限 20MB */
    private static final long MAX_SIZE = 20L * 1024 * 1024;

    /** 允许的附件后缀：规则文档 + 常见办公文档 */
    private static final Set<String> ALLOWED_EXT = Set.of(
        "pdf", "md", "markdown", "txt", "doc", "docx"
    );

    /** 允许的海报图片后缀 */
    private static final Set<String> IMAGE_EXT = Set.of("jpg", "jpeg", "png", "gif", "webp");

    /** 后缀到 Content-Type 的映射（Map.of 最多 10 对，这里 11 项用 ofEntries） */
    private static final Map<String, String> MIME = Map.ofEntries(
        Map.entry("pdf", "application/pdf"),
        Map.entry("md", "text/markdown; charset=UTF-8"),
        Map.entry("markdown", "text/markdown; charset=UTF-8"),
        Map.entry("txt", "text/plain; charset=UTF-8"),
        Map.entry("doc", "application/msword"),
        Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        Map.entry("jpg", "image/jpeg"),
        Map.entry("jpeg", "image/jpeg"),
        Map.entry("png", "image/png"),
        Map.entry("gif", "image/gif"),
        Map.entry("webp", "image/webp")
    );

    private final SysOssMapper ossMapper;

    /** 附件本地存储目录，可用 ${dicego.designer-file.dir} 覆盖 */
    @Value("${dicego.designer-file.dir:./dicego-data/designer-file}")
    private String fileDir;

    /** 上传作品附件，返回 ossId 与下载 url（投稿时把 ossId 一并提交） */
    @PostMapping("/upload")
    public R<Map<String, Object>> upload(@RequestPart("file") MultipartFile file) {
        if (LoginHelper.getUserId() == null) {
            return R.fail(401, "请先登录");
        }
        if (file.isEmpty()) {
            return R.fail("文件为空");
        }
        if (file.getSize() > MAX_SIZE) {
            return R.fail("附件不能超过 20MB");
        }

        String original = StrUtil.blankToDefault(file.getOriginalFilename(), "attachment");
        String ext = FileUtil.extName(original).toLowerCase();
        if (!ALLOWED_EXT.contains(ext)) {
            return R.fail("仅支持 pdf / md / txt / doc / docx 文件");
        }

        return saveFile(file, ext, original, "/api/designer-file/");
    }

    /** 上传作品海报（图片，需登录），返回 ossId 与直显 url（投稿时写入 posterOssId） */
    @PostMapping("/poster/upload")
    public R<Map<String, Object>> uploadPoster(@RequestPart("file") MultipartFile file) {
        if (LoginHelper.getUserId() == null) {
            return R.fail(401, "请先登录");
        }
        if (file.isEmpty()) {
            return R.fail("文件为空");
        }
        if (file.getSize() > MAX_SIZE) {
            return R.fail("海报不能超过 20MB");
        }
        String original = StrUtil.blankToDefault(file.getOriginalFilename(), "poster");
        String ext = FileUtil.extName(original).toLowerCase();
        if (!IMAGE_EXT.contains(ext)) {
            return R.fail("仅支持 jpg / png / gif / webp 图片");
        }
        return saveFile(file, ext, original, "/api/designer-file/poster/");
    }

    /** 落盘 + 写 sys_oss，返回统一响应 */
    private R<Map<String, Object>> saveFile(MultipartFile file, String ext, String original, String urlPrefix) {
        long ossId = IdWorker.getId();
        String fileName = ossId + "." + ext;
        Path dir = Paths.get(fileDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(fileName).normalize();
            if (!target.startsWith(dir)) {
                return R.fail("非法文件名");
            }
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target);
            }
        } catch (IOException e) {
            return R.fail("文件保存失败：" + e.getMessage());
        }

        String url = urlPrefix + ossId;
        SysOss oss = new SysOss();
        oss.setOssId(ossId);
        oss.setFileName(fileName);
        oss.setOriginalName(original);
        oss.setFileSuffix(ext);
        oss.setUrl(url);
        oss.setService("dicego-local");
        ossMapper.insert(oss);

        return R.ok(Map.of("ossId", ossId, "url", url, "fileName", original));
    }

    /** 下载作品附件（需登录；浏览器下载带 token，故不做 @SaIgnore） */
    @GetMapping("/{ossId}")
    public void download(@PathVariable Long ossId, HttpServletResponse response) throws IOException {
        SysOss oss = ossMapper.selectById(ossId);
        if (oss == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        Path dir = Paths.get(fileDir).toAbsolutePath().normalize();
        Path file = dir.resolve(oss.getFileName()).normalize();
        if (!file.startsWith(dir) || !Files.exists(file)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        response.setContentType(MIME.getOrDefault(oss.getFileSuffix(), "application/octet-stream"));
        String original = StrUtil.blankToDefault(oss.getOriginalName(), oss.getFileName());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(original, java.nio.charset.StandardCharsets.UTF_8));
        Files.copy(file, response.getOutputStream());
    }

    /**
     * 海报直显（图片内联，无需登录）：供作品列表 <img src> 直接加载。
     * 海报是上架展示用的公开图片，与可能含未公开设计稿的附件不同，故 @SaIgnore。
     */
    @SaIgnore
    @GetMapping("/poster/{ossId}")
    public void poster(@PathVariable Long ossId, HttpServletResponse response) throws IOException {
        SysOss oss = ossMapper.selectById(ossId);
        if (oss == null || !IMAGE_EXT.contains(oss.getFileSuffix())) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        Path dir = Paths.get(fileDir).toAbsolutePath().normalize();
        Path file = dir.resolve(oss.getFileName()).normalize();
        if (!file.startsWith(dir) || !Files.exists(file)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        response.setContentType(MIME.getOrDefault(oss.getFileSuffix(), "image/png"));
        response.setHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=86400");
        Files.copy(file, response.getOutputStream());
    }
}
