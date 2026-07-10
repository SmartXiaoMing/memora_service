package com.voicethink.api.service.transcript;

import com.voicethink.api.model.transcript.TranscriptResult;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.*;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TranscriptFlowIntegrationTest {

    private static final String DEVICE_ID = "TEST_DEVICE_001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TranscriptJobService transcriptJobService;

    @Autowired
    private TranscriptBatchService transcriptBatchService;

    @BeforeEach
    void cleanTestDirs() throws Exception {
        deleteRecursively(Paths.get("data/test-audio"));
        deleteRecursively(Paths.get("data/test-transcripts"));
        deleteRecursively(Paths.get("data/test-transcript-pending"));
        deleteRecursively(Paths.get("data/test-transcript-merged"));
    }

    @Test
    @Order(1)
    void smallUpload_queuesThenIdleFlushCompletes() throws Exception {
        uploadWav("clip1.wav");

        // 短音频先入队，尚未生成 job
        assertTrue(listJobs(DEVICE_ID).isEmpty() || listJobs(DEVICE_ID).stream()
                .noneMatch(j -> TranscriptJobService.STATUS_COMPLETED.equals(j.getStatus())));

        transcriptBatchService.flushPendingNow(DEVICE_ID);

        TranscriptResult completed = waitForAnyCompleted(DEVICE_ID, 30);
        assertEquals(TranscriptJobService.STATUS_COMPLETED, completed.getStatus(),
                "转写应完成: " + completed.getErrorMessage());
        assertFalse(completed.getTranscript().isEmpty());
        assertEquals(List.of("clip1.wav"), completed.getSourceFileNames());
    }

    @Test
    @Order(2)
    void multipleSmallUploads_mergeBatch() throws Exception {
        Path dir = Paths.get("data/test-audio", DEVICE_ID);
        Files.createDirectories(dir);
        createSilentWav(dir.resolve("part_a.wav"), 3);
        createSilentWav(dir.resolve("part_b.wav"), 3);

        // 模拟已上传：直接入队（各 3 秒，合计 6 秒达 minBatchSec）
        transcriptBatchService.onAudioUploaded(DEVICE_ID, dir.resolve("part_a.wav"));
        String jobId = transcriptBatchService.onAudioUploaded(DEVICE_ID, dir.resolve("part_b.wav"));
        assertNotNull(jobId, "第二段入队后应自动触发合并转写");

        TranscriptResult completed = waitForJob(jobId, 60);
        assertEquals(TranscriptJobService.STATUS_COMPLETED, completed.getStatus(),
                completed.getErrorMessage());
        assertTrue(completed.getSourceFileNames().size() >= 2);
        assertTrue(Boolean.TRUE.equals(completed.getMerged()));
    }

    @Test
    @Order(3)
    void transcriptApi_returnsListAndDetail() throws Exception {
        uploadWav("api_test.wav");
        transcriptBatchService.flushPendingNow(DEVICE_ID);
        TranscriptResult done = waitForAnyCompleted(DEVICE_ID, 30);

        mockMvc.perform(get("/transcripts/api/all")
                        .header("X-API-Token", "test-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[?(@.jobId)].jobId").exists());

        mockMvc.perform(get("/transcripts/api/job/" + done.getJobId())
                        .header("X-API-Token", "test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.transcript").isArray())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    @Order(4)
    void transcriptProcessor_mockMode_producesExpectedStructure() throws Exception {
        Path deviceDir = Paths.get("data/test-audio", DEVICE_ID);
        Files.createDirectories(deviceDir);
        Path audio = deviceDir.resolve("manual_test.wav");
        Files.write(audio, buildMinimalWavBytes());

        String jobId = transcriptJobService.submitJob(DEVICE_ID, audio, List.of("manual_test.wav"));
        TranscriptResult result = transcriptJobService.processJob(jobId);

        assertEquals(TranscriptJobService.STATUS_COMPLETED, result.getStatus());
        assertEquals(2, result.getTranscript().size());
        assertEquals("myself", result.getTranscript().get(0).getSpeaker());
    }

    private void uploadWav(String name) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", name, "audio/wav", buildMinimalWavBytes());
        mockMvc.perform(multipart("/d/upload_audio")
                        .file(file)
                        .param("device_id", DEVICE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    private List<TranscriptResult> listJobs(String deviceId) {
        return transcriptJobService.listByDevice(deviceId).stream()
                .map(s -> transcriptJobService.getResult(s.getJobId()))
                .filter(r -> r != null)
                .toList();
    }

    private TranscriptResult waitForJob(String jobId, int timeoutSec) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutSec * 1000L;
        while (System.currentTimeMillis() < deadline) {
            TranscriptResult r = transcriptJobService.getResult(jobId);
            if (r != null && (TranscriptJobService.STATUS_COMPLETED.equals(r.getStatus())
                    || TranscriptJobService.STATUS_FAILED.equals(r.getStatus()))) {
                return r;
            }
            TimeUnit.MILLISECONDS.sleep(200);
        }
        TranscriptResult last = transcriptJobService.getResult(jobId);
        if (last != null) {
            return last;
        }
        fail("等待转写完成超时, jobId=" + jobId);
        return null;
    }

    private static void createSilentWav(Path path, int seconds) throws Exception {
        Files.createDirectories(path.getParent());
        ProcessBuilder pb = new ProcessBuilder(
                "ffmpeg", "-y", "-f", "lavfi", "-i", "anullsrc=r=16000:cl=mono",
                "-t", String.valueOf(seconds), path.toAbsolutePath().toString());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
        if (p.waitFor() != 0 || !Files.exists(path)) {
            throw new IllegalStateException("无法生成测试 wav: " + path);
        }
    }

    private TranscriptResult waitForAnyCompleted(String deviceId, int timeoutSec) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutSec * 1000L;
        while (System.currentTimeMillis() < deadline) {
            for (var summary : transcriptJobService.listByDevice(deviceId)) {
                TranscriptResult r = transcriptJobService.getResult(summary.getJobId());
                if (r != null && TranscriptJobService.STATUS_COMPLETED.equals(r.getStatus())) {
                    return r;
                }
                if (r != null && TranscriptJobService.STATUS_FAILED.equals(r.getStatus())) {
                    return r;
                }
            }
            TimeUnit.MILLISECONDS.sleep(200);
        }
        fail("等待转写完成超时, deviceId=" + deviceId);
        return null;
    }

    private static byte[] buildMinimalWavBytes() {
        byte[] header = new byte[44];
        header[0] = 'R';
        header[1] = 'I';
        header[2] = 'F';
        header[3] = 'F';
        header[8] = 'W';
        header[9] = 'A';
        header[10] = 'V';
        header[11] = 'E';
        header[12] = 'f';
        header[13] = 'm';
        header[14] = 't';
        header[15] = ' ';
        return header;
    }

    private static void deleteRecursively(Path path) throws Exception {
        if (!Files.exists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        }
    }
}
