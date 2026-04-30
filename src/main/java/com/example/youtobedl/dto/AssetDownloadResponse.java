package com.example.youtobedl.dto;

public class AssetDownloadResponse {

    private final boolean available;
    private final String fileName;
    private final String downloadUrl;
    private final String message;

    private AssetDownloadResponse(boolean available, String fileName, String downloadUrl, String message) {
        this.available = available;
        this.fileName = fileName;
        this.downloadUrl = downloadUrl;
        this.message = message;
    }

    public static AssetDownloadResponse available(String fileName, String downloadUrl, String message) {
        return new AssetDownloadResponse(true, fileName, downloadUrl, message);
    }

    public static AssetDownloadResponse unavailable(String message) {
        return new AssetDownloadResponse(false, null, null, message);
    }

    public boolean isAvailable() {
        return available;
    }

    public String getFileName() {
        return fileName;
    }

    public String getDownloadUrl() {
        return downloadUrl;
    }

    public String getMessage() {
        return message;
    }
}
