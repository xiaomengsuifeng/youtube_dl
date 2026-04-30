package com.example.youtobedl.dto;

public class DownloadBundleResponse {

    private final String videoId;
    private final AssetDownloadResponse video;
    private final AssetDownloadResponse audio;

    public DownloadBundleResponse(
            String videoId,
            AssetDownloadResponse video,
            AssetDownloadResponse audio) {
        this.videoId = videoId;
        this.video = video;
        this.audio = audio;
    }

    public String getVideoId() {
        return videoId;
    }

    public AssetDownloadResponse getVideo() {
        return video;
    }

    public AssetDownloadResponse getAudio() {
        return audio;
    }
}
