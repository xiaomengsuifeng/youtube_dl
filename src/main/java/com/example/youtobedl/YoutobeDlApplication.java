package com.example.youtobedl;

import com.example.youtobedl.config.YoutubeDownloaderProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(YoutubeDownloaderProperties.class)
public class YoutobeDlApplication {

    public static void main(String[] args) {
        SpringApplication.run(YoutobeDlApplication.class, args);
    }
}
