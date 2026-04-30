package com.example.youtobedl.dto;

import javax.validation.constraints.NotBlank;

public class DownloadRequest {

    @NotBlank(message = "url must not be blank")
    private String url;

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }
}
