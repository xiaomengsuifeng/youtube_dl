package com.example.youtobedl.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "youtube.downloader")
public class YoutubeDownloaderProperties {

    private String outputDir = "downloads";
    private String ytDlpCommand = "yt-dlp";
    private String ffmpegLocation;
    private String proxy;
    private long timeoutSeconds = 1200L;

    public String getOutputDir() {
        return outputDir;
    }

    public void setOutputDir(String outputDir) {
        this.outputDir = outputDir;
    }

    public String getYtDlpCommand() {
        return ytDlpCommand;
    }

    public void setYtDlpCommand(String ytDlpCommand) {
        this.ytDlpCommand = ytDlpCommand;
    }

    public String getFfmpegLocation() {
        return ffmpegLocation;
    }

    public void setFfmpegLocation(String ffmpegLocation) {
        this.ffmpegLocation = ffmpegLocation;
    }

    public String getProxy() {
        return proxy;
    }

    public void setProxy(String proxy) {
        this.proxy = proxy;
    }

    public long getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(long timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }

}
