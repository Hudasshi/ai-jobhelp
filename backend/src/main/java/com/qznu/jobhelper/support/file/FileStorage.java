package com.qznu.jobhelper.support.file;

import com.qznu.jobhelper.common.exception.BizException;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 本地简历文件存储。
 *
 * <p>数据库只保存相对路径，真实文件名使用 UUID，防止路径穿越和重名覆盖。</p>
 */
@Component
public class FileStorage {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "txt");

    private final Path root;

    /**
     * 将上传目录规范化为绝对路径，后续所有文件操作都限制在该根目录下。
     */
    public FileStorage(@Value("${file.upload-dir}") String uploadDir) {
        this.root = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    /** 应用启动时确保上传目录存在。 */
    @PostConstruct
    public void init() throws IOException {
        Files.createDirectories(root);
    }

    /**
     * 校验大小与扩展名后，以 UUID 文件名保存文件。
     *
     * <p>原始文件名只作为展示元数据返回，不参与磁盘路径，避免重名覆盖、
     * 路径穿越和特殊字符问题。</p>
     */
    public StoredFile store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择简历文件");
        }
        if (file.getSize() > 10L * 1024 * 1024) {
            throw BizException.badRequest("简历文件不能超过10MB");
        }

        String original = file.getOriginalFilename() == null ? "resume.txt" : file.getOriginalFilename();
        String extension = extension(original);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw BizException.badRequest("仅支持 PDF、DOCX、TXT 简历");
        }

        String storedName = UUID.randomUUID() + "." + extension;
        Path target = root.resolve(storedName).normalize();
        if (!target.startsWith(root)) {
            throw BizException.badRequest("非法文件路径");
        }

        try {
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw new IllegalStateException("保存简历文件失败", exception);
        }
        return new StoredFile(storedName, original, file.getSize(), extension);
    }

    /**
     * 把数据库中的相对路径解析成真实文件路径，并再次校验没有越出上传根目录。
     */
    public Path resolve(String relativePath) {
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw BizException.badRequest("非法文件路径");
        }
        return target;
    }

    /**
     * 删除文件但不抛出业务异常。用于事务回滚和定期清理，
     * 删除失败由孤儿文件扫描继续兜底。
     */
    public void deleteQuietly(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (Exception ignored) {
            // 文件删除失败不阻断数据库主事务；清理任务会继续补偿。
        }
    }

    /**
     * 列出受控上传目录中的普通文件（只返回文件名）。
     *
     * <p>孤儿扫描使用这个方法，不依赖数据库路径；即使注销事务已经把
     * user_resume 行删掉，也不会留下永不清理的物理文件。</p>
     */
    public List<String> listStoredFileNames() {
        List<String> names = new ArrayList<>();
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isRegularFile)
                    .map(path -> root.relativize(path).toString())
                    .forEach(names::add);
        } catch (IOException exception) {
            throw new IllegalStateException("读取上传目录失败", exception);
        }
        return names;
    }

    private String extension(String name) {
        int index = name.lastIndexOf('.');
        if (index < 0) {
            return "";
        }
        return name.substring(index + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * 文件落盘后的元数据快照。
     *
     * @param relativePath 数据库保存的相对路径
     * @param originalName 用户上传时的原始文件名
     * @param size         文件字节数
     * @param extension     小写扩展名
     */
    public record StoredFile(String relativePath, String originalName, long size, String extension) {
    }
}
