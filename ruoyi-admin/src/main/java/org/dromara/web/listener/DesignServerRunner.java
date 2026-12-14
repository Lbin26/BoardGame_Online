package org.dromara.web.listener;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 辅助设计服务（design-server）自启动。
 *
 * <p>设计工作台的样本库、机制库、关键词重组、数值模拟由独立的 Node 服务提供。
 * 以往需要手动执行 {@code npm run dev} 才能使用，本 Runner 让「启动后端 = 全部就绪」：
 * <ol>
 *   <li>先探测内部端口是否已有实例（复用，避免重复启动 / 端口顺延）；</li>
 *   <li>未运行时按配置定位编译产物 {@code dist/design-server/src/main.js} 并拉起；</li>
 *   <li>轮询 health 直到就绪；</li>
 *   <li>注册 JVM 关闭钩子，后端退出时一并回收子进程。</li>
 * </ol>
 * 任何失败都只记日志，绝不影响后端启动。
 */
@Slf4j
@Component
@Order(90)
public class DesignServerRunner implements ApplicationRunner {

    /** 内部设计服务端口；对外统一由后端 /design-api 反向代理 */
    @Value("${dicego.design.port:8090}")
    private int port;

    @Value("${dicego.design.enabled:true}")
    private boolean enabled;

    /** node 可执行文件，默认走 PATH；如 IDEA 环境找不到可配置为绝对路径 */
    @Value("${dicego.design.node-executable:node}")
    private String nodeExecutable;

    /**
     * node 启动参数，默认限制老生代堆 256MB。
     *
     * <p>设计服务与 JVM 共存在 2 核 2G 机器上，Node 默认堆上限会按物理内存推导到
     * 数百 MB，模拟 worker 突发分配时可能触发系统 OOM Killer（连 JVM 一起被杀）。
     * 显式封顶后超限只在子进程内报 JavaScript heap out of memory，代理层返回 500，
     * 主服务不受影响；确实需要更大堆时改这个配置即可。
     */
    @Value("${dicego.design.node-args:--max-old-space-size=256}")
    private String nodeArgs;

    /**
     * 模拟 worker 的堆上限（MB），透传给设计服务的 {@code DESIGN_SIM_HEAP_MB}。
     *
     * <p>worker 线程与主进程共享同一个进程 RSS，设计服务代码里默认给到 1024MB，
     * 在 2G 机器上等于把整机内存押给一次模拟，故这里默认收到 384MB。同时只允许
     * 一个模拟在跑（设计服务内部并发闸为 1），最坏情况约 640MB。
     */
    @Value("${dicego.design.sim-heap-mb:384}")
    private int simHeapMb;

    /** 显式指定设计服务目录（含 dist 的那层），留空则自动从工作目录向上查找 */
    @Value("${dicego.design.home:}")
    private String homeOverride;

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("辅助设计服务自启动已关闭（dicego.design.enabled=false）");
            return;
        }
        if (isAlive()) {
            log.info("辅助设计服务已在 {}:{} 运行，复用现有实例", internalBase(), port);
            return;
        }
        Path mainJs = resolveMainJs();
        if (mainJs == null) {
            log.warn("辅助设计服务启动跳过：未找到 dist/design-server/src/main.js，"
                + "请在 tools/design-server 执行 npm run build，或配置 dicego.design.home");
            return;
        }
        try {
            start(mainJs);
            log.info("辅助设计服务已拉起：{}（内部端口 {}）", mainJs, port);
        } catch (Exception e) {
            log.warn("辅助设计服务自启动失败（不影响后端）: {}", e.getMessage());
        }
    }

    /**
     * 确保设计服务在运行（供代理在转发失败时兜底调用）。
     *
     * @return 服务是否就绪
     */
    public boolean ensureStarted() {
        if (!enabled) return false;
        if (isAlive()) return true;
        Path mainJs = resolveMainJs();
        if (mainJs == null) return false;
        try {
            start(mainJs);
        } catch (Exception e) {
            log.warn("辅助设计服务兜底启动失败: {}", e.getMessage());
        }
        return isAlive();
    }

    /** 探测内部服务是否健康 */
    private boolean isAlive() {
        try (HttpResponse resp = HttpRequest.get(internalBase() + "/design-api/health")
            .timeout(1500).execute()) {
            return resp.getStatus() == 200 && StrUtil.containsIgnoreCase(resp.body(), "ok");
        } catch (Exception ignored) {
            return false;
        }
    }

    private void start(Path mainJs) throws IOException {
        Path logFile = Paths.get("logs", "design-server.log").toAbsolutePath();
        try {
            Files.createDirectories(logFile.getParent());
        } catch (IOException ignored) {
            // 日志目录创建失败不阻断启动，只是输出丢了
        }

        List<String> command = new ArrayList<>();
        command.add(nodeExecutable);
        if (StrUtil.isNotBlank(nodeArgs)) {
            for (String arg : nodeArgs.trim().split("\\s+")) {
                if (StrUtil.isNotBlank(arg)) command.add(arg);
            }
        }
        command.add(mainJs.toString());

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(mainJs.getParent().getParent().getParent().getParent().toFile());
        pb.environment().put("DESIGN_PORT", String.valueOf(port));
        pb.environment().put("DESIGN_SIM_HEAP_MB", String.valueOf(simHeapMb));
        pb.redirectErrorStream(true);
        if (Files.isWritable(logFile.getParent())) {
            pb.redirectOutput(logFile.toFile());
        }
        Process process = pb.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (process.isAlive()) {
                process.destroy();
                try {
                    if (!process.waitFor(5, TimeUnit.SECONDS)) {
                        process.destroyForcibly();
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        }, "design-server-stop"));

        // 轮询最多 15 秒（模拟 worker 预算 15s，启动本身很快）
        for (int i = 0; i < 30; i++) {
            if (isAlive()) {
                return;
            }
            if (!process.isAlive()) {
                throw new IOException("设计服务进程提前退出，详见 logs/design-server.log");
            }
            sleep(500);
        }
        log.warn("辅助设计服务已拉起但 15 秒内未通过健康检查，详见 {}", logFile);
    }

    /** 编译产物相对 design-server 目录的路径 */
    private static final String MAIN_JS_REL = "dist/design-server/src/main.js";

    /**
     * 定位设计服务编译产物。按可靠性依次尝试：显式配置 → 本类所在 classes/jar 位置推断
     * （与启动工作目录无关）→ 工作目录向上查找 → 工作目录一级子目录（从父目录启动时）。
     */
    private Path resolveMainJs() {
        if (StrUtil.isNotBlank(homeOverride)) {
            return regular(Paths.get(homeOverride, MAIN_JS_REL));
        }
        Path fromClass = resolveFromClassLocation();
        if (fromClass != null) {
            return fromClass;
        }
        File cwd = new File(System.getProperty("user.dir"));
        File dir = cwd;
        for (int i = 0; i < 8 && dir != null; i++) {
            Path p = regular(dir.toPath().resolve("tools/design-server/" + MAIN_JS_REL));
            if (p != null) {
                return p;
            }
            dir = dir.getParentFile();
        }
        File[] children = cwd.listFiles(File::isDirectory);
        if (children != null) {
            for (File child : children) {
                Path p = regular(child.toPath().resolve("tools/design-server/" + MAIN_JS_REL));
                if (p != null) {
                    return p;
                }
            }
        }
        return null;
    }

    /** 从本类所在 classes/jar 位置向上推断项目根，避免依赖启动工作目录 */
    private Path resolveFromClassLocation() {
        try {
            java.net.URL url = DesignServerRunner.class.getProtectionDomain()
                .getCodeSource().getLocation();
            Path code = Paths.get(url.toURI());
            Path base = Files.isDirectory(code) ? code : code.getParent();
            for (int i = 0; i < 8 && base != null; i++) {
                Path p = regular(base.resolve("tools/design-server/" + MAIN_JS_REL));
                if (p != null) {
                    return p;
                }
                base = base.getParent();
            }
        } catch (Exception ignored) {
            // classpath 不可推断时继续走工作目录探测
        }
        return null;
    }

    private static Path regular(Path path) {
        return Files.isRegularFile(path) ? path.toAbsolutePath() : null;
    }

    private String internalBase() {
        return "http://127.0.0.1:" + port;
    }

    private static void sleep(long ms) {
        try {
            TimeUnit.MILLISECONDS.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
