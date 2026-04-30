# youtobe-dl

一个基于 Spring Boot 的 YouTube 视频和音频下载 proof of concept。项目将 `yt-dlp` 和可选的 ffmpeg 封装为 Web API，并提供一个独立的中文静态页面用于发起下载请求。

## 功能

- 校验并规范化 YouTube 链接。
- 支持单文件下载接口。
- 支持生成视频和音频 bundle。
- 自动检测本地 `tools/yt-dlp.exe` 和 `tools/ffmpeg/bin/ffmpeg.exe`。
- 在没有 ffmpeg 时回退到兼容格式下载。
- 使用 Mock 的 `CommandExecutor` 覆盖核心服务和控制器测试，避免测试时真实访问网络。

## 技术栈

- Java 8 source compatibility，本地可使用 JDK 17 运行测试。
- Spring Boot 2.7.18。
- Maven。
- 静态 HTML 前端，无额外构建步骤。

## 主要接口

- `POST /api/youtube/download`

  请求体：

  ```json
  { "url": "https://www.youtube.com/watch?v=abc123" }
  ```

- `POST /api/youtube/bundle`

  请求体：

  ```json
  { "url": "https://www.youtube.com/watch?v=abc123" }
  ```

- `GET /api/youtube/files/{videoId}/{assetType}`

  `assetType` 支持 `video` 和 `audio`。

## 本地运行

```powershell
mvn test
mvn spring-boot:run
```

默认端口为 `8081`，配置位于 `src/main/resources/application.yml`。

## 配置

```yaml
youtube:
  downloader:
    output-dir: downloads
    yt-dlp-command: yt-dlp
    ffmpeg-location:
    proxy: ${YOUTUBE_PROXY:${HTTPS_PROXY:${HTTP_PROXY:}}}
    timeout-seconds: 1200
server:
  port: 8081
```

下载产物、日志、本地二进制工具和 IDE 配置不会提交到仓库。

## 测试

```powershell
mvn test
```

当前测试覆盖 URL 校验、命令构造、bundle 输出路径、控制器响应、文件下载和错误处理等核心行为。
