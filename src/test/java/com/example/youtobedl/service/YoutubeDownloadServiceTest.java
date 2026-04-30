package com.example.youtobedl.service;

import com.example.youtobedl.command.CommandExecutor;
import com.example.youtobedl.command.ProcessResult;
import com.example.youtobedl.config.YoutubeDownloaderProperties;
import com.example.youtobedl.dto.DownloadBundleResponse;
import com.example.youtobedl.dto.DownloadResponse;
import com.example.youtobedl.exception.DownloadFailedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class YoutubeDownloadServiceTest {

    @TempDir
    Path tempDir;

    private CommandExecutor commandExecutor;
    private YoutubeDownloaderProperties properties;
    private YoutubeDownloadService service;
    private Path detectedFfmpegDirectory;
    private Path detectedYtDlpExecutable;

    @BeforeEach
    void setUp() {
        commandExecutor = mock(CommandExecutor.class);
        properties = new YoutubeDownloaderProperties();
        properties.setOutputDir(tempDir.resolve("downloads").toString());
        properties.setYtDlpCommand("yt-dlp");
        properties.setTimeoutSeconds(60L);
        detectedFfmpegDirectory = tempDir.resolve(Paths.get("project-tools", "ffmpeg", "bin"));
        detectedYtDlpExecutable = tempDir.resolve(Paths.get("project-tools", "yt-dlp.exe"));
        service = new YoutubeDownloadService(commandExecutor, properties, detectedFfmpegDirectory, detectedYtDlpExecutable);
    }

    @Test
    void shouldDownloadVideoForValidYoutubeUrl() throws Exception {
        String downloadedFile = tempDir.resolve("downloads").resolve("demo-abc123.mp4").toString();
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenReturn(new ProcessResult(0, downloadedFile + System.lineSeparator(), ""));

        DownloadResponse response = service.download("https://www.youtube.com/watch?v=abc123");

        assertThat(response.getFileName()).isEqualTo("demo-abc123.mp4");
        assertThat(response.getFilePath()).isEqualTo(downloadedFile);

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getValue()).contains("https://www.youtube.com/watch?v=abc123");
        assertThat(commandCaptor.getValue()).contains("--print", "after_move:filepath");
        assertThat(commandCaptor.getValue()).contains("18/b");
    }

    @Test
    void shouldAcceptShortYoutubeUrl() throws Exception {
        String downloadedFile = tempDir.resolve("downloads").resolve("demo-short.mp4").toString();
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenReturn(new ProcessResult(0, downloadedFile + System.lineSeparator(), ""));

        DownloadResponse response = service.download("https://youtu.be/short");

        assertThat(response.getFileName()).isEqualTo("demo-short.mp4");
    }

    @Test
    void shouldStripPlaylistParametersAndDisablePlaylistDownload() throws Exception {
        String downloadedFile = tempDir.resolve("downloads").resolve("demo-abc123.mp4").toString();
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenReturn(new ProcessResult(0, downloadedFile + System.lineSeparator(), ""));

        service.download("https://www.youtube.com/watch?v=abc123&list=RDabc123&start_radio=1");

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getValue()).contains("--no-playlist");
        assertThat(commandCaptor.getValue()).contains("https://www.youtube.com/watch?v=abc123");
        assertThat(commandCaptor.getValue())
                .allMatch(part -> !part.contains("list=RDabc123"))
                .allMatch(part -> !part.contains("start_radio=1"));
    }

    @Test
    void shouldAutoDetectBundledYtDlpExecutable() throws Exception {
        Files.createDirectories(detectedYtDlpExecutable.getParent());
        Files.write(detectedYtDlpExecutable, new byte[0]);

        String downloadedFile = tempDir.resolve("downloads").resolve("demo-abc123.mp4").toString();
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenReturn(new ProcessResult(0, downloadedFile + System.lineSeparator(), ""));

        service.download("https://www.youtube.com/watch?v=abc123");

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getValue().get(0)).isEqualTo(detectedYtDlpExecutable.toAbsolutePath().normalize().toString());
    }

    @Test
    void shouldRejectBlankUrl() {
        assertThatThrownBy(() -> service.download("  "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("url must not be blank");
    }

    @Test
    void shouldRejectMalformedUrl() {
        assertThatThrownBy(() -> service.download("not-a-url"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("url must be a valid YouTube link");
    }

    @Test
    void shouldRejectUnsupportedScheme() {
        assertThatThrownBy(() -> service.download("ftp://www.youtube.com/watch?v=abc123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("url must be a valid YouTube link");
    }

    @Test
    void shouldRejectNonYoutubeHost() {
        assertThatThrownBy(() -> service.download("https://example.com/video"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("url must be a YouTube link");
    }

    @Test
    void shouldUseMergedFormatWhenFfmpegLocationConfigured() throws Exception {
        properties.setFfmpegLocation("C:\\tools\\ffmpeg\\bin");
        String downloadedFile = tempDir.resolve("downloads").resolve("demo-abc123.mp4").toString();
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenReturn(new ProcessResult(0, downloadedFile + System.lineSeparator(), ""));

        service.download("https://www.youtube.com/watch?v=abc123");

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getValue()).contains("bv*+ba/b");
        assertThat(commandCaptor.getValue()).contains("--ffmpeg-location", "C:\\tools\\ffmpeg\\bin");
    }

    @Test
    void shouldAutoDetectConfiguredDefaultFfmpegDirectory() throws Exception {
        Files.createDirectories(detectedFfmpegDirectory);
        Files.write(detectedFfmpegDirectory.resolve("ffmpeg.exe"), new byte[0]);

        String downloadedFile = tempDir.resolve("downloads").resolve("demo-abc123.mp4").toString();
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenReturn(new ProcessResult(0, downloadedFile + System.lineSeparator(), ""));

        service.download("https://www.youtube.com/watch?v=abc123");

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getValue()).contains("bv*+ba/b");
        assertThat(commandCaptor.getValue()).contains("--ffmpeg-location", detectedFfmpegDirectory.toString());
    }

    @Test
    void shouldThrowWhenCommandFails() throws Exception {
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenReturn(new ProcessResult(1, "", "unable to download"));

        assertThatThrownBy(() -> service.download("https://www.youtube.com/watch?v=abc123"))
                .isInstanceOf(DownloadFailedException.class)
                .hasMessage("yt-dlp command failed: unable to download");
    }

    @Test
    void shouldThrowWhenCommandTimesOut() throws Exception {
        when(commandExecutor.execute(anyList(), any(Duration.class)))
                .thenThrow(new TimeoutException("timeout"));

        assertThatThrownBy(() -> service.download("https://www.youtube.com/watch?v=abc123"))
                .isInstanceOf(DownloadFailedException.class)
                .hasMessage("yt-dlp execution timed out");
    }

    @Test
    void shouldDownloadBundleVideoAndAudio() throws Exception {
        doAnswer(invocation -> {
            List<String> command = invocation.getArgument(0);
            if (command.contains("--audio-format")) {
                String audioPath = tempDir.resolve("downloads").resolve("requests").resolve("abc123").resolve("audio.mp3").toString();
                return new ProcessResult(0, audioPath + System.lineSeparator(), "");
            }
            String videoPath = tempDir.resolve("downloads").resolve("requests").resolve("abc123").resolve("video.mp4").toString();
            return new ProcessResult(0, videoPath + System.lineSeparator(), "");
        }).when(commandExecutor).execute(anyList(), any(Duration.class));

        DownloadBundleResponse response = service.downloadBundle("https://www.youtube.com/watch?v=abc123");

        assertThat(response.getVideoId()).isEqualTo("abc123");
        assertThat(response.getVideo().isAvailable()).isTrue();
        assertThat(response.getAudio().isAvailable()).isTrue();

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor, times(2)).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getAllValues())
                .allMatch(command -> !command.contains("--write-auto-subs"));
    }

    @Test
    void shouldDownloadBundleFromPlaylistUrlAsSingleVideo() throws Exception {
        doAnswer(invocation -> {
            List<String> command = invocation.getArgument(0);
            if (command.contains("--audio-format")) {
                String audioPath = tempDir.resolve("downloads").resolve("requests").resolve("abc123").resolve("audio.mp3").toString();
                return new ProcessResult(0, audioPath + System.lineSeparator(), "");
            }
            String videoPath = tempDir.resolve("downloads").resolve("requests").resolve("abc123").resolve("video.mp4").toString();
            return new ProcessResult(0, videoPath + System.lineSeparator(), "");
        }).when(commandExecutor).execute(anyList(), any(Duration.class));

        service.downloadBundle("https://www.youtube.com/watch?v=abc123&list=RDabc123&start_radio=1");

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor, times(2)).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getAllValues())
                .allMatch(command -> command.contains("--no-playlist"))
                .allMatch(command -> command.contains("https://www.youtube.com/watch?v=abc123"))
                .allMatch(command -> command.stream().noneMatch(part -> part.contains("list=RDabc123")))
                .allMatch(command -> command.stream().noneMatch(part -> part.contains("start_radio=1")));
    }

    @Test
    void shouldExtractBundleAudioFromDownloadedVideoWhenFfmpegIsAvailable() throws Exception {
        Files.createDirectories(detectedFfmpegDirectory);
        Files.write(detectedFfmpegDirectory.resolve("ffmpeg.exe"), new byte[0]);

        doAnswer(invocation -> {
            List<String> command = invocation.getArgument(0);
            String executable = command.get(0);
            if (executable.endsWith("ffmpeg.exe")) {
                Path audioPath = tempDir.resolve("downloads").resolve("requests").resolve("abc123").resolve("audio.mp3");
                Files.createDirectories(audioPath.getParent());
                Files.write(audioPath, new byte[] {1, 2, 3});
                return new ProcessResult(0, "", "");
            }

            String videoPath = tempDir.resolve("downloads").resolve("requests").resolve("abc123").resolve("video.mp4").toString();
            return new ProcessResult(0, videoPath + System.lineSeparator(), "");
        }).when(commandExecutor).execute(anyList(), any(Duration.class));

        DownloadBundleResponse response = service.downloadBundle("https://www.youtube.com/watch?v=abc123");

        assertThat(response.getVideo().isAvailable()).isTrue();
        assertThat(response.getAudio().isAvailable()).isTrue();
        assertThat(response.getAudio().getFileName()).isEqualTo("audio.mp3");

        ArgumentCaptor<List<String>> commandCaptor = newCommandCaptor();
        verify(commandExecutor, times(2)).execute(commandCaptor.capture(), any(Duration.class));
        assertThat(commandCaptor.getAllValues().get(0)).contains("yt-dlp");
        assertThat(commandCaptor.getAllValues().get(1).get(0)).endsWith("ffmpeg.exe");
        assertThat(commandCaptor.getAllValues())
                .allMatch(command -> !command.contains("--audio-format"))
                .allMatch(command -> !command.contains("--write-auto-subs"));
    }

    @Test
    void shouldResolveBundleAssetsByVideoIdAndType() throws Exception {
        Path requestDirectory = tempDir.resolve("downloads").resolve("requests").resolve("abc123");
        Files.createDirectories(requestDirectory);
        Path videoPath = requestDirectory.resolve("video.mp4");
        Path audioPath = requestDirectory.resolve("audio.mp3");
        Files.write(videoPath, new byte[] {1});
        Files.write(audioPath, new byte[] {2});

        assertThat(service.resolveAssetPath("abc123", "video")).isEqualTo(videoPath);
        assertThat(service.resolveAssetPath("abc123", "audio")).isEqualTo(audioPath);
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<List<String>> newCommandCaptor() {
        return ArgumentCaptor.forClass((Class<List<String>>) (Class<?>) List.class);
    }
}

