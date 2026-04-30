package com.example.youtobedl.dto;

public class DownloadResponse {

    private final String fileName;
    private final String filePath;

    public DownloadResponse(String fileName, String filePath) {
        this.fileName = fileName;
        this.filePath = filePath;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFilePath() {
        return filePath;
    }
}
