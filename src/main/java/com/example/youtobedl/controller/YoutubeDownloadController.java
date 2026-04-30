package com.example.youtobedl.controller;

import com.example.youtobedl.dto.DownloadBundleResponse;
import com.example.youtobedl.dto.DownloadRequest;
import com.example.youtobedl.dto.DownloadResponse;
import com.example.youtobedl.service.YoutubeDownloadService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.net.MalformedURLException;
import java.nio.file.Path;

@Validated
@RestController
@RequestMapping("/api/youtube")
public class YoutubeDownloadController {

    private static final Logger log = LoggerFactory.getLogger(YoutubeDownloadController.class);

    private final YoutubeDownloadService youtubeDownloadService;

    public YoutubeDownloadController(YoutubeDownloadService youtubeDownloadService) {
        this.youtubeDownloadService = youtubeDownloadService;
    }

    @PostMapping("/download")
    public DownloadResponse download(@Valid @RequestBody DownloadRequest request) {
        return youtubeDownloadService.download(request.getUrl());
    }

    @PostMapping("/bundle")
    public DownloadBundleResponse downloadBundle(@Valid @RequestBody DownloadRequest request) {
        // 第一步：记录接口入参，标记一次 bundle 下载流程开始。
        log.info("Received bundle download request, url={}", request.getUrl());

        // 第二步：调用服务层执行视频和音频的下载流程。
        DownloadBundleResponse response = youtubeDownloadService.downloadBundle(request.getUrl());

        // 第三步：记录处理结果，方便排查某个资源是在哪一步缺失的。
        log.info(
                "Bundle download request completed, videoId={}, videoAvailable={}, audioAvailable={}",
                response.getVideoId(),
                response.getVideo() != null && response.getVideo().isAvailable(),
                response.getAudio() != null && response.getAudio().isAvailable());
        return response;
    }

    @GetMapping("/files/{videoId}/{assetType}")
    public ResponseEntity<UrlResource> downloadFile(
            @PathVariable String videoId,
            @PathVariable String assetType) throws MalformedURLException {
        Path filePath = youtubeDownloadService.resolveAssetPath(videoId, assetType);
        UrlResource resource = new UrlResource(filePath.toUri());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
    }
}
