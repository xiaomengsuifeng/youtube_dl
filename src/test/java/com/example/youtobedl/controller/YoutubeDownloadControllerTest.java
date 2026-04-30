package com.example.youtobedl.controller;

import com.example.youtobedl.dto.AssetDownloadResponse;
import com.example.youtobedl.dto.DownloadBundleResponse;
import com.example.youtobedl.dto.DownloadResponse;
import com.example.youtobedl.exception.DownloadFailedException;
import com.example.youtobedl.exception.GlobalExceptionHandler;
import com.example.youtobedl.service.YoutubeDownloadService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(YoutubeDownloadController.class)
@Import(GlobalExceptionHandler.class)
class YoutubeDownloadControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private YoutubeDownloadService youtubeDownloadService;

    @Test
    void shouldReturnSuccessResponse() throws Exception {
        when(youtubeDownloadService.download(anyString()))
                .thenReturn(new DownloadResponse("demo.mp4", "downloads/demo.mp4"));

        mockMvc.perform(post("/api/youtube/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://www.youtube.com/watch?v=abc123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("demo.mp4"))
                .andExpect(jsonPath("$.filePath").value("downloads/demo.mp4"));
    }

    @Test
    void shouldReturnBundleResponse() throws Exception {
        when(youtubeDownloadService.downloadBundle(anyString()))
                .thenReturn(new DownloadBundleResponse(
                        "abc123",
                        AssetDownloadResponse.available("video.mp4", "/api/youtube/files/abc123/video", null),
                        AssetDownloadResponse.available("audio.mp3", "/api/youtube/files/abc123/audio", null)
                ));

        mockMvc.perform(post("/api/youtube/bundle")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://www.youtube.com/watch?v=abc123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.videoId").value("abc123"))
                .andExpect(jsonPath("$.video.fileName").value("video.mp4"))
                .andExpect(jsonPath("$.audio.fileName").value("audio.mp3"))
                .andExpect(jsonPath("$.lyrics").doesNotExist());
    }

    @Test
    void shouldRejectEmptyUrl() throws Exception {
        mockMvc.perform(post("/api/youtube/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("url must not be blank"));
    }

    @Test
    void shouldRejectInvalidRequestBody() throws Exception {
        mockMvc.perform(post("/api/youtube/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("request body is invalid"));
    }

    @Test
    void shouldReturnDownloadFailureResponse() throws Exception {
        when(youtubeDownloadService.download(anyString()))
                .thenThrow(new DownloadFailedException("yt-dlp command failed"));

        mockMvc.perform(post("/api/youtube/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://www.youtube.com/watch?v=abc123\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("yt-dlp command failed"));
    }

    @Test
    void shouldDownloadGeneratedFile() throws Exception {
        Path tempFile = Files.createTempFile("youtube-download-controller", ".txt");
        Files.write(tempFile, "demo".getBytes());
        doReturn(tempFile).when(youtubeDownloadService).resolveAssetPath("abc123", "audio");

        try {
            mockMvc.perform(get("/api/youtube/files/abc123/audio"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Disposition", "attachment; filename=\"" + tempFile.getFileName() + "\""))
                    .andExpect(content().bytes("demo".getBytes()));
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }
}
