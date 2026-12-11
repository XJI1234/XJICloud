package com.xjicloud.eci.lifecycle;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 容器训练入口契约：训练失败/空产物/上传失败都必须让容器以非零码退出，否则云侧会把失败当成功。
 * <p>
 * 用本机 python3 + 假训练脚本 + 假 OSS HTTP 端点运行真实脚本，不连云。
 */
class BootstrapScriptContractTest {

    private static final int TRAIN_OK = 0;
    private static final int TRAIN_FAILED = 1;

    @TempDir
    Path tempDir;

    private Path root;
    private Path scripts;
    private Path imageFile;
    private HttpServer uploadServer;
    private final AtomicInteger uploadStatus = new AtomicInteger(200);
    private final AtomicInteger completionStatus = new AtomicInteger(200);
    private final AtomicInteger artifactUploads = new AtomicInteger();
    private final AtomicInteger completionUploads = new AtomicInteger();
    private final AtomicReference<byte[]> artifactBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        Assumptions.assumeTrue(pythonAvailable(), "需要本机 python3 运行 bootstrap 契约测试");
        root = Files.createDirectories(tempDir.resolve("root"));
        scripts = Files.createDirectories(tempDir.resolve("scripts"));
        imageFile = tempDir.resolve("image.jpg");
        Files.writeString(imageFile, "jpeg");
        uploadServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        uploadServer.createContext("/output",
                exchange -> record(exchange, artifactUploads, artifactBody, uploadStatus));
        uploadServer.createContext("/completed",
                exchange -> record(exchange, completionUploads, null, completionStatus));
        uploadServer.start();
    }

    /** 停止只用于本测试的本地上传服务。 */
    @AfterEach
    void stopUploadServer() {
        if (uploadServer != null) {
            uploadServer.stop(0);
        }
    }

    /** 带旧导出和高步数检查点重试时，只交付当前训练写入的字节。 */
    @Test
    void retryUploadsOnlyTheCurrentPly() throws Exception {
        writeStalePly("exports/job-contract.ply");
        writeStalePly("results/job-contract/ply/point_cloud_900.ply");
        writeTrainingScriptsWithPly(TRAIN_OK, "current-ply");

        ProcessResult result = runBootstrap();

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(artifactUploads.get()).isEqualTo(1);
        assertThat(artifactBody.get()).isEqualTo("current-ply".getBytes(StandardCharsets.UTF_8));
        assertThat(completionUploads.get()).isEqualTo(1);
    }

    /** 没有新产物时，无论旧 PLY 在哪个候选位置，都不能上传或标记成功。 */
    @ParameterizedTest
    @ValueSource(strings = {"exports/job-contract.ply", "results/job-contract/ply/point_cloud_900.ply"})
    void retryWithoutNewPlyDoesNotUploadStalePly(String stalePath) throws Exception {
        writeStalePly(stalePath);
        writeTrainingScripts(TRAIN_OK);

        ProcessResult result = runBootstrap();

        assertThat(artifactUploads.get()).as("stale PLY must not be uploaded").isZero();
        assertThat(completionUploads.get()).isZero();
        assertThat(result.exitCode()).as(result.output()).isNotZero();
    }

    @Test
    void successfulTrainingUploadsTheArtifactThenTheCompletionMarker() throws Exception {
        writeTrainingScriptsWithPly(TRAIN_OK, "current-ply");

        ProcessResult result = runBootstrap();

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(artifactUploads.get()).isEqualTo(1);
        assertThat(artifactBody.get()).isEqualTo("current-ply".getBytes(StandardCharsets.UTF_8));
        assertThat(completionUploads.get()).as("a normal completion writes the marker").isEqualTo(1);
    }

    @Test
    void trainingScriptsUseImageVirtualEnvironmentEvenWhenLoginShellChangedPath() throws Exception {
        Path bin = Files.createDirectories(tempDir.resolve(".venv/bin"));
        Path python = bin.resolve("python");
        Files.writeString(python, "#!/bin/sh\necho image-python-selected\n");
        assertThat(python.toFile().setExecutable(true)).isTrue();
        writeTrainingScriptsWithPly(TRAIN_OK, "current-ply");
        Files.writeString(scripts.resolve("prepare_building.sh"), "#!/bin/bash\npython\n");
        ProcessResult result = runBootstrap();
        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("image-python-selected");
    }

    @Test
    void failedTrainingStillUploadsTheDiagnosticPlyButFailsWithoutACompletionMarker() throws Exception {
        writeStalePly("exports/job-contract.ply");
        writeTrainingScriptsWithPly(TRAIN_FAILED, "diagnostic-ply");

        ProcessResult result = runBootstrap();

        assertThat(result.exitCode()).as("training failure must never exit 0").isNotZero();
        assertThat(artifactUploads.get())
                .as("the permitted diagnostic upload is restored")
                .isEqualTo(1);
        assertThat(artifactBody.get()).isEqualTo("diagnostic-ply".getBytes(StandardCharsets.UTF_8));
        assertThat(completionUploads.get())
                .as("a failed run must not write the completion marker")
                .isZero();
        assertThat(result.output()).contains("train exit=1");
    }

    @Test
    void emptyPlyFailsWithoutUploadingAnEmptyArtifact() throws Exception {
        writeTrainingScriptsWithPly(TRAIN_OK, "");

        ProcessResult result = runBootstrap();

        assertThat(result.exitCode()).as("an empty model must not be reported as success").isNotZero();
        assertThat(artifactUploads.get()).isZero();
        assertThat(completionUploads.get()).isZero();
    }

    @Test
    void missingPlyFails() throws Exception {
        writeTrainingScripts(TRAIN_OK);

        ProcessResult result = runBootstrap();

        assertThat(result.exitCode()).isNotZero();
        assertThat(artifactUploads.get()).isZero();
        assertThat(completionUploads.get()).isZero();
    }

    @Test
    void artifactUploadFailureFailsTheRunWithoutACompletionMarker() throws Exception {
        writeTrainingScriptsWithPly(TRAIN_OK, "current-ply");
        uploadStatus.set(500);

        ProcessResult result = runBootstrap();

        assertThat(result.exitCode()).as("a failed artifact upload must not be reported as success").isNotZero();
        assertThat(artifactUploads.get()).isEqualTo(1);
        assertThat(completionUploads.get()).isZero();
    }

    @Test
    void completionMarkerUploadFailureFailsTheRun() throws Exception {
        writeTrainingScriptsWithPly(TRAIN_OK, "current-ply");
        completionStatus.set(500);

        ProcessResult result = runBootstrap();

        assertThat(result.exitCode()).as("without the completion marker the run cannot succeed").isNotZero();
        assertThat(artifactUploads.get()).isEqualTo(1);
        assertThat(completionUploads.get()).isEqualTo(1);
    }

    /** 记录一次上传（产物或完成标记）并按配置状态应答。 */
    private void record(HttpExchange exchange, AtomicInteger counter, AtomicReference<byte[]> artifact, AtomicInteger status)
            throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        counter.incrementAndGet();
        if (artifact != null) {
            artifact.set(body);
        }
        exchange.sendResponseHeaders(status.get(), -1);
        exchange.close();
    }

    private void writeTrainingScripts(int trainExit) throws IOException {
        writeScript("prepare_building.sh", 0);
        writeScript("run_colmap_sparse.sh", 0);
        writeScript("run_gsplat_train.sh", trainExit);
    }

    private void writeScript(String name, int exitCode) throws IOException {
        Path script = scripts.resolve(name);
        Files.writeString(script, "#!/usr/bin/env bash\nexit " + exitCode + "\n");
    }

    /** 让假训练脚本在其收到的 ROOT_DIR 中写入本次产物。 */
    private void writeTrainingScriptsWithPly(int trainExit, String contents) throws IOException {
        writeTrainingScripts(trainExit);
        Files.writeString(scripts.resolve("run_gsplat_train.sh"), """
                #!/usr/bin/env bash
                set -e
                ply_dir="$ROOT_DIR/results/$1/ply"
                mkdir -p "$ply_dir"
                printf '%%s' '%s' > "$ply_dir/point_cloud_100.ply"
                exit %d
                """.formatted(contents, trainExit));
    }

    /** 模拟此前执行在持久目录中遗留的产物。 */
    private void writeStalePly(String relativePath) throws IOException {
        Path ply = root.resolve(relativePath);
        Files.createDirectories(ply.getParent());
        Files.writeString(ply, "old-ply");
    }

    private ProcessResult runBootstrap() throws Exception {
        Path script = Path.of("scripts", "3dgs-bootstrap.py");
        assertThat(script).exists();
        ProcessBuilder builder = new ProcessBuilder("python3", script.toString());
        builder.environment().put("ROOT_DIR", root.toString());
        builder.environment().put("BUILDING", "job-contract");
        builder.environment().put("XJI_SCRIPTS_DIR", scripts.toString());
        builder.environment().put("XJI_INPUT_FILES_JSON",
                "[{\"fileName\":\"image.jpg\",\"downloadUrl\":\"" + imageFile.toUri() + "\"}]");
        builder.environment().put("XJI_OUTPUT_UPLOAD_URL",
                "http://127.0.0.1:" + uploadServer.getAddress().getPort() + "/output");
        builder.environment().put("XJI_COMPLETION_UPLOAD_URL",
                "http://127.0.0.1:" + uploadServer.getAddress().getPort() + "/completed");
        builder.redirectErrorStream(true);
        Process process = builder.start();
        byte[] output = process.getInputStream().readAllBytes();
        boolean finished = process.waitFor(60, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
        }
        assertThat(finished).as("bootstrap script must finish").isTrue();
        return new ProcessResult(process.exitValue(), new String(output, StandardCharsets.UTF_8));
    }

    private static boolean pythonAvailable() {
        try {
            Process process = new ProcessBuilder("python3", "--version")
                    .redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (IOException | InterruptedException ex) {
            return false;
        }
    }

    private record ProcessResult(int exitCode, String output) {
    }
}
