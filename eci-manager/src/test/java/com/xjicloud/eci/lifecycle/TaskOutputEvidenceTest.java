package com.xjicloud.eci.lifecycle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.eci.oss.OssStorageService;
import com.xjicloud.eci.task.EciTaskEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 输出产物证据：只有 env 声明的对象存在且非空才算确认。 */
class TaskOutputEvidenceTest {

    private final OssStorageService oss = mock(OssStorageService.class);
    private final TaskOutputEvidence evidence = new TaskOutputEvidence(oss, new ObjectMapper());

    @Test
    void declaredOutputObjectMustExistAndBeNonEmpty() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"projects/p/datasets/d/jobs/j/exec/model.ply\"}");
        when(oss.objectSize("projects/p/datasets/d/jobs/j/exec/model.ply")).thenReturn(1024L);

        TaskOutputEvidence.Result result = evidence.verify(task);

        assertThat(result.outcome()).isEqualTo(TaskOutputEvidence.Outcome.CONFIRMED);
        assertThat(result.detail()).contains("model.ply");
    }

    @Test
    void emptyOutputObjectIsRejected() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"output.ply\"}");
        when(oss.objectSize("output.ply")).thenReturn(0L);

        assertThat(evidence.verify(task).outcome()).isEqualTo(TaskOutputEvidence.Outcome.REJECTED);
    }

    @Test
    void missingOutputObjectIsRejected() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"output.ply\"}");
        when(oss.objectSize("output.ply")).thenReturn(-1L);

        assertThat(evidence.verify(task).outcome()).isEqualTo(TaskOutputEvidence.Outcome.REJECTED);
        assertThat(evidence.verify(task).detail()).contains("未上传");
    }

    @Test
    void artifactWithoutCompletionMarkerIsRejected() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"outputs/x/model.ply\","
                + "\"XJI_COMPLETION_OSS_KEY\":\"outputs/x/model.ply.completed\"}");
        when(oss.objectSize("outputs/x/model.ply")).thenReturn(1024L);
        when(oss.objectSize("outputs/x/model.ply.completed")).thenReturn(-1L);

        TaskOutputEvidence.Result result = evidence.verify(task);

        assertThat(result.outcome()).isEqualTo(TaskOutputEvidence.Outcome.REJECTED);
        assertThat(result.detail()).contains("完成证据");
    }

    @Test
    void artifactAndCompletionMarkerConfirmTheExecution() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"outputs/x/model.ply\","
                + "\"XJI_COMPLETION_OSS_KEY\":\"outputs/x/model.ply.completed\"}");
        when(oss.objectSize("outputs/x/model.ply")).thenReturn(1024L);
        when(oss.objectSize("outputs/x/model.ply.completed")).thenReturn(48L);

        TaskOutputEvidence.Result result = evidence.verify(task);

        assertThat(result.outcome()).isEqualTo(TaskOutputEvidence.Outcome.CONFIRMED);
        assertThat(result.detail()).contains("完成标记");
    }

    @Test
    void emptyCompletionMarkerIsRejected() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"outputs/x/model.ply\","
                + "\"XJI_COMPLETION_OSS_KEY\":\"outputs/x/model.ply.completed\"}");
        when(oss.objectSize("outputs/x/model.ply")).thenReturn(1024L);
        when(oss.objectSize("outputs/x/model.ply.completed")).thenReturn(0L);

        assertThat(evidence.verify(task).outcome()).isEqualTo(TaskOutputEvidence.Outcome.REJECTED);
    }

    @Test
    void unreadableCompletionMarkerIsUnavailable() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"outputs/x/model.ply\","
                + "\"XJI_COMPLETION_OSS_KEY\":\"outputs/x/model.ply.completed\"}");
        when(oss.objectSize("outputs/x/model.ply")).thenReturn(1024L);
        when(oss.objectSize("outputs/x/model.ply.completed"))
                .thenThrow(new IllegalStateException("OSS 未配置/未启用"));

        assertThat(evidence.verify(task).outcome()).isEqualTo(TaskOutputEvidence.Outcome.UNAVAILABLE);
    }

    @Test
    void legacyTaskWithoutCompletionDeclarationKeepsArtifactRule() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"outputs/x/model.ply\"}");
        when(oss.objectSize("outputs/x/model.ply")).thenReturn(1024L);

        TaskOutputEvidence.Result result = evidence.verify(task);

        assertThat(result.outcome()).isEqualTo(TaskOutputEvidence.Outcome.CONFIRMED);
        assertThat(result.detail()).contains("存量");
    }

    @Test
    void taskWithoutDeclaredOutputRequiresNoEvidence() {
        assertThat(evidence.verify(task(null)).outcome()).isEqualTo(TaskOutputEvidence.Outcome.NOT_REQUIRED);
        assertThat(evidence.verify(task("{\"ROOT_DIR\":\"/data\"}")).outcome())
                .isEqualTo(TaskOutputEvidence.Outcome.NOT_REQUIRED);
        assertThat(evidence.verify(task("not-json")).outcome()).isEqualTo(TaskOutputEvidence.Outcome.NOT_REQUIRED);
    }

    @Test
    void unreadableOssIsUnavailableInsteadOfSuccessOrFailure() {
        EciTaskEntity task = task("{\"XJI_OUTPUT_OSS_KEY\":\"output.ply\"}");
        when(oss.objectSize("output.ply")).thenThrow(new IllegalStateException("OSS 未配置/未启用"));

        TaskOutputEvidence.Result result = evidence.verify(task);

        assertThat(result.outcome()).isEqualTo(TaskOutputEvidence.Outcome.UNAVAILABLE);
        assertThat(result.detail()).contains("OSS");
    }

    private static EciTaskEntity task(String envJson) {
        EciTaskEntity task = new EciTaskEntity();
        task.setEnvJson(envJson);
        return task;
    }
}
