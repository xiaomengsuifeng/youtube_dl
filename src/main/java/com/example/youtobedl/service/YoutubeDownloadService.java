package com.example.youtobedl.service;

import com.example.youtobedl.command.CommandExecutor;
import com.example.youtobedl.command.ProcessResult;
import com.example.youtobedl.config.YoutubeDownloaderProperties;
import com.example.youtobedl.dto.AssetDownloadResponse;
import com.example.youtobedl.dto.DownloadBundleResponse;
import com.example.youtobedl.dto.DownloadResponse;
import com.example.youtobedl.exception.DownloadFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

@Service
public class YoutubeDownloadService {

    private static final Logger log = LoggerFactory.getLogger(YoutubeDownloadService.class);
    private static final Pattern WATCH_VIDEO_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{6,}$");
    private static final String YOUTUBE_DOMAIN = "youtube.com";
    private static final String SHORT_DOMAIN = "youtu.be";
    private static final String FORMAT_WITH_FFMPEG = "bv*+ba/b";
    private static final String FORMAT_WITHOUT_FFMPEG = "18/b";
    private static final Path DEFAULT_YT_DLP_EXECUTABLE = Paths.get("tools", "yt-dlp.exe");
    private static final Path DEFAULT_FFMPEG_DIRECTORY = Paths.get("tools", "ffmpeg", "bin");
    private static final String REQUEST_DIRECTORY_NAME = "requests";
    private static final String VIDEO_PREFIX = "video.";
    private static final String AUDIO_PREFIX = "audio.";
    private static final String AUDIO_FILE_NAME = "audio.mp3";

    private final CommandExecutor commandExecutor;
    private final YoutubeDownloaderProperties properties;
    private final Path defaultFfmpegDirectory;
    private final Path defaultYtDlpExecutable;

    @Autowired
    public YoutubeDownloadService(CommandExecutor commandExecutor, YoutubeDownloaderProperties properties) {
        this(commandExecutor, properties, DEFAULT_FFMPEG_DIRECTORY, DEFAULT_YT_DLP_EXECUTABLE);
    }

    YoutubeDownloadService(
            CommandExecutor commandExecutor,
            YoutubeDownloaderProperties properties,
            Path defaultFfmpegDirectory,
            Path defaultYtDlpExecutable) {
        this.commandExecutor = commandExecutor;
        this.properties = properties;
        this.defaultFfmpegDirectory = defaultFfmpegDirectory;
        this.defaultYtDlpExecutable = defaultYtDlpExecutable;
    }

    public static class DownloadedMedia {

        private final String videoId;
        private final Path videoPath;
        private final Path audioPath;

        public DownloadedMedia(String videoId, Path videoPath, Path audioPath) {
            this.videoId = videoId;
            this.videoPath = videoPath;
            this.audioPath = audioPath;
        }

        public String getVideoId() {
            return videoId;
        }

        public Path getVideoPath() {
            return videoPath;
        }

        public Path getAudioPath() {
            return audioPath;
        }
    }

    public DownloadResponse download(String url) {
        long workflowStartNanos = System.nanoTime();
        log.info("开始单文件下载，原始链接={}", url);
        String normalizedUrl = normalizeAndValidateUrl(url);
        Path outputDirectory = createOutputDirectory();
        String ytDlpCommand = resolveYtDlpCommand();
        String ffmpegLocation = resolveFfmpegLocation();
        List<String> command = buildCommand(normalizedUrl, outputDirectory, ffmpegLocation, ytDlpCommand);

        ProcessResult result = runCommand(command);
        if (result.getExitCode() != 0) {
            throw new DownloadFailedException(buildFailureMessage(result.getStderr(), result.getStdout()));
        }

        String filePath = extractFilePath(result.getStdout());
        String fileName = Paths.get(filePath).getFileName().toString();
        log.info("单文件下载完成，文件名={}, 文件路径={}, 总耗时={}", fileName, filePath, formatElapsed(workflowStartNanos));
        return new DownloadResponse(fileName, filePath);
    }

    public DownloadBundleResponse downloadBundle(String url) {
        long workflowStartNanos = System.nanoTime();
        log.info("开始整包下载，原始链接={}", url);
        // 第一步：标准化并校验前端传入的 YouTube 链接，提前拦截非法请求。
        log.info("Starting bundle download workflow, rawUrl={}", url);
        String normalizedUrl = normalizeAndValidateUrl(url);

        // 第二步：从标准化后的链接中提取视频 ID，后续目录隔离和文件访问都依赖该 ID。
        String videoId = extractVideoId(normalizedUrl);

        // 第三步：创建当前视频专属的请求目录，确保视频和音频文件互不干扰。
        Path requestDirectory = createRequestDirectory(videoId);

        // 第四步：解析 ffmpeg 位置，决定 yt-dlp 是否可以走更完整的音视频合并流程。
        String ffmpegLocation = resolveFfmpegLocation();
        String ytDlpCommand = resolveYtDlpCommand();
        log.info(
                "整包下载上下文已准备，标准链接={}, 视频ID={}, 请求目录={}, yt-dlp={}, ffmpeg={}",
                normalizedUrl,
                videoId,
                requestDirectory,
                ytDlpCommand,
                StringUtils.hasText(ffmpegLocation) ? ffmpegLocation : "not-configured");
        log.info(
                "Bundle request context prepared, normalizedUrl={}, videoId={}, requestDirectory={}, ytDlpCommand={}, ffmpegLocation={}",
                normalizedUrl,
                videoId,
                requestDirectory,
                ytDlpCommand,
                StringUtils.hasText(ffmpegLocation) ? ffmpegLocation : "not-configured");

        // 第五步：先清理当前视频 ID 下的旧产物，避免历史文件影响本次结果判断。
        deleteMatchingFiles(requestDirectory, VIDEO_PREFIX + "*");
        deleteMatchingFiles(requestDirectory, AUDIO_PREFIX + "*");
        log.info("历史产物清理完成，视频ID={}, 目录={}", videoId, requestDirectory);
        log.info("Existing bundle artifacts cleaned, videoId={}, requestDirectory={}", videoId, requestDirectory);

        // 第六步：下载视频文件，失败时立即终止并向上抛出异常。
        log.info("Downloading video asset, videoId={}", videoId);
        long videoPhaseStartNanos = System.nanoTime();
        log.info("开始下载视频，视频ID={}", videoId);
        Path videoPath = downloadRequiredAsset(buildVideoCommand(normalizedUrl, requestDirectory, ffmpegLocation, ytDlpCommand));
        log.info("视频下载完成，视频ID={}, 文件={}, 耗时={}", videoId, videoPath, formatElapsed(videoPhaseStartNanos));

        // 第七步：优先直接从已下载视频中提取 mp3，避免再次请求网络；只有在无法本地提取时才回退到独立音频下载。
        log.info("Preparing audio asset, videoId={}", videoId);
        long audioPhaseStartNanos = System.nanoTime();
        log.info("开始生成音频，视频ID={}", videoId);
        Path audioPath = prepareAudioAsset(normalizedUrl, videoId, requestDirectory, ytDlpCommand, ffmpegLocation, videoPath);
        log.info("音频生成完成，视频ID={}, 文件={}, 耗时={}", videoId, audioPath, formatElapsed(audioPhaseStartNanos));

        // 第八步：组装 bundle 响应，把两个资源的下载信息统一返回给控制层。
        log.info(
                "整包下载完成，视频ID={}, 视频文件={}, 音频文件={}, 总耗时={}",
                videoId,
                videoPath,
                audioPath,
                formatElapsed(workflowStartNanos));
        log.info(
                "Bundle download workflow completed, videoId={}, videoPath={}, audioPath={}",
                videoId,
                videoPath,
                audioPath);
        return new DownloadBundleResponse(
                videoId,
                buildAssetResponse(videoId, "video", videoPath, null),
                buildAssetResponse(videoId, "audio", audioPath, null));
    }

    public DownloadedMedia downloadVideoAndAudioToDirectory(String url, Path requestDirectory) {
        long workflowStartNanos = System.nanoTime();
        String normalizedUrl = normalizeAndValidateUrl(url);
        String videoId = extractVideoId(normalizedUrl);
        Path normalizedRequestDirectory = requestDirectory.toAbsolutePath().normalize();
        try {
            Files.createDirectories(normalizedRequestDirectory);
        } catch (IOException exception) {
            throw new DownloadFailedException("Failed to create request directory", exception);
        }

        String ffmpegLocation = resolveFfmpegLocation();
        String ytDlpCommand = resolveYtDlpCommand();
        deleteMatchingFiles(normalizedRequestDirectory, VIDEO_PREFIX + "*");
        deleteMatchingFiles(normalizedRequestDirectory, AUDIO_PREFIX + "*");

        log.info(
                "Bundle download context prepared, normalizedUrl={}, videoId={}, requestDirectory={}, ytDlpCommand={}, ffmpegLocation={}",
                normalizedUrl,
                videoId,
                normalizedRequestDirectory,
                ytDlpCommand,
                StringUtils.hasText(ffmpegLocation) ? ffmpegLocation : "not-configured");

        Path videoPath = downloadRequiredAsset(buildVideoCommand(normalizedUrl, normalizedRequestDirectory, ffmpegLocation, ytDlpCommand));
        Path audioPath = prepareAudioAsset(normalizedUrl, videoId, normalizedRequestDirectory, ytDlpCommand, ffmpegLocation, videoPath);
        log.info("Bundle media generated, videoId={}, videoPath={}, audioPath={}, elapsed={}",
                videoId, videoPath, audioPath, formatElapsed(workflowStartNanos));
        return new DownloadedMedia(videoId, videoPath, audioPath);
    }

    public Path resolveAssetPath(String videoId, String assetType) {
        String normalizedVideoId = validateVideoId(videoId);
        Path requestDirectory = resolveRequestDirectory(normalizedVideoId);
        if ("video".equals(assetType)) {
            return requireAsset(requestDirectory, VIDEO_PREFIX + "*");
        }
        if ("audio".equals(assetType)) {
            return requireAsset(requestDirectory, AUDIO_PREFIX + "*");
        }
        throw new IllegalArgumentException("asset type must be one of: video, audio");
    }

    private String normalizeAndValidateUrl(String url) {
        if (!StringUtils.hasText(url)) {
            throw new IllegalArgumentException("url must not be blank");
        }

        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!StringUtils.hasText(scheme) || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                throw new IllegalArgumentException("url must be a valid YouTube link");
            }
            if (!StringUtils.hasText(host)) {
                throw new IllegalArgumentException("url must be a valid YouTube link");
            }

            String normalizedHost = host.toLowerCase(Locale.ROOT);
            if (!isYoutubeHost(normalizedHost)) {
                throw new IllegalArgumentException("url must be a YouTube link");
            }
            return sanitizeYoutubeUrl(uri, normalizedHost);
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("url must be a valid YouTube link", exception);
        }
    }

    private boolean isYoutubeHost(String host) {
        return SHORT_DOMAIN.equals(host) || host.equals(YOUTUBE_DOMAIN) || host.endsWith("." + YOUTUBE_DOMAIN);
    }

    private String sanitizeYoutubeUrl(URI uri, String normalizedHost) throws URISyntaxException {
        if (SHORT_DOMAIN.equals(normalizedHost)) {
            return new URI(
                    uri.getScheme(),
                    uri.getUserInfo(),
                    normalizedHost,
                    uri.getPort(),
                    uri.getPath(),
                    null,
                    null)
                    .toString();
        }

        if ("/watch".equals(uri.getPath())) {
            String videoId = extractVideoIdFromQuery(uri.getQuery());
            if (StringUtils.hasText(videoId)) {
                return new URI(
                        uri.getScheme(),
                        uri.getUserInfo(),
                        normalizedHost,
                        uri.getPort(),
                        uri.getPath(),
                        "v=" + videoId,
                        null)
                        .toString();
            }
        }

        return new URI(
                uri.getScheme(),
                uri.getUserInfo(),
                normalizedHost,
                uri.getPort(),
                uri.getPath(),
                uri.getQuery(),
                uri.getFragment())
                .toString();
    }

    private String extractVideoId(String normalizedUrl) {
        try {
            URI uri = new URI(normalizedUrl);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (SHORT_DOMAIN.equals(host)) {
                String path = uri.getPath();
                if (StringUtils.hasText(path) && path.length() > 1) {
                    return validateVideoId(path.substring(1));
                }
            }
            String query = uri.getQuery();
            String videoIdFromQuery = extractVideoIdFromQuery(query);
            if (StringUtils.hasText(videoIdFromQuery)) {
                return validateVideoId(videoIdFromQuery);
            }
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("url must be a valid YouTube link", exception);
        }
        throw new IllegalArgumentException("url must contain a valid YouTube video id");
    }

    private String extractVideoIdFromQuery(String query) {
        if (!StringUtils.hasText(query)) {
            return null;
        }

        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && "v".equals(pair[0])) {
                return pair[1];
            }
        }
        return null;
    }

    private String validateVideoId(String videoId) {
        if (!StringUtils.hasText(videoId) || !WATCH_VIDEO_ID_PATTERN.matcher(videoId).matches()) {
            throw new IllegalArgumentException("video id is invalid");
        }
        return videoId;
    }

    private Path createOutputDirectory() {
        Path outputDirectory = Paths.get(properties.getOutputDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(outputDirectory);
            return outputDirectory;
        } catch (IOException exception) {
            throw new DownloadFailedException("Failed to create output directory", exception);
        }
    }

    private Path createRequestDirectory(String videoId) {
        Path requestDirectory = resolveRequestDirectory(videoId);
        try {
            Files.createDirectories(requestDirectory);
            return requestDirectory;
        } catch (IOException exception) {
            throw new DownloadFailedException("Failed to create request directory", exception);
        }
    }

    private Path resolveRequestDirectory(String videoId) {
        return createOutputDirectory().resolve(REQUEST_DIRECTORY_NAME).resolve(videoId).toAbsolutePath().normalize();
    }

    private List<String> buildCommand(String url, Path outputDirectory, String ffmpegLocation, String ytDlpCommand) {
        List<String> command = new ArrayList<String>();
        command.add(ytDlpCommand);
        addProxyArguments(command);
        command.add("--no-progress");
        command.add("--no-warnings");
        command.add("--no-playlist");
        command.add("-f");
        command.add(resolveFormatSelector(ffmpegLocation));
        command.add("-P");
        command.add(outputDirectory.toString());
        command.add("-o");
        command.add("%(title)s-%(id)s.%(ext)s");
        command.add("--print");
        command.add("after_move:filepath");
        if (StringUtils.hasText(ffmpegLocation)) {
            command.add("--ffmpeg-location");
            command.add(ffmpegLocation);
        }
        command.add(url);
        return command;
    }

    private List<String> buildVideoCommand(String url, Path requestDirectory, String ffmpegLocation, String ytDlpCommand) {
        List<String> command = new ArrayList<String>();
        command.add(ytDlpCommand);
        addProxyArguments(command);
        command.add("--no-progress");
        command.add("--no-warnings");
        command.add("--no-playlist");
        command.add("-f");
        command.add(resolveFormatSelector(ffmpegLocation));
        command.add("-P");
        command.add(requestDirectory.toString());
        command.add("-o");
        command.add(VIDEO_PREFIX + "%(ext)s");
        command.add("--print");
        command.add("after_move:filepath");
        if (StringUtils.hasText(ffmpegLocation)) {
            command.add("--ffmpeg-location");
            command.add(ffmpegLocation);
            command.add("--merge-output-format");
            command.add("mp4");
        }
        command.add(url);
        return command;
    }

    private List<String> buildAudioCommand(String url, Path requestDirectory, String ffmpegLocation, String ytDlpCommand) {
        List<String> command = new ArrayList<String>();
        command.add(ytDlpCommand);
        addProxyArguments(command);
        command.add("--no-progress");
        command.add("--no-warnings");
        command.add("--no-playlist");
        command.add("-x");
        command.add("--audio-format");
        command.add("mp3");
        command.add("--audio-quality");
        command.add("0");
        command.add("-P");
        command.add(requestDirectory.toString());
        command.add("-o");
        command.add(AUDIO_PREFIX + "%(ext)s");
        command.add("--print");
        command.add("after_move:filepath");
        if (StringUtils.hasText(ffmpegLocation)) {
            command.add("--ffmpeg-location");
            command.add(ffmpegLocation);
        }
        command.add(url);
        return command;
    }

    private List<String> buildAudioExtractCommand(Path videoPath, Path audioPath, String ffmpegExecutable) {
        List<String> command = new ArrayList<String>();
        command.add(ffmpegExecutable);
        command.add("-y");
        command.add("-i");
        command.add(videoPath.toString());
        command.add("-vn");
        command.add("-codec:a");
        command.add("libmp3lame");
        command.add("-q:a");
        command.add("0");
        command.add(audioPath.toString());
        return command;
    }

    private String resolveFormatSelector(String ffmpegLocation) {
        return StringUtils.hasText(ffmpegLocation) ? FORMAT_WITH_FFMPEG : FORMAT_WITHOUT_FFMPEG;
    }

    private void addProxyArguments(List<String> command) {
        if (StringUtils.hasText(properties.getProxy())) {
            command.add("--proxy");
            command.add(properties.getProxy().trim());
        }
    }

    private String resolveYtDlpCommand() {
        String configuredCommand = StringUtils.hasText(properties.getYtDlpCommand())
                ? properties.getYtDlpCommand().trim()
                : "yt-dlp";

        Path configuredPath = Paths.get(configuredCommand).toAbsolutePath().normalize();
        if (Files.exists(configuredPath)) {
            return configuredPath.toString();
        }

        Path detectedExecutable = defaultYtDlpExecutable.toAbsolutePath().normalize();
        String normalizedConfiguredCommand = configuredCommand.toLowerCase(Locale.ROOT);
        if (("yt-dlp".equals(normalizedConfiguredCommand) || "yt-dlp.exe".equals(normalizedConfiguredCommand))
                && Files.exists(detectedExecutable)) {
            return detectedExecutable.toString();
        }
        return configuredCommand;
    }

    private String resolveFfmpegLocation() {
        if (StringUtils.hasText(properties.getFfmpegLocation())) {
            return properties.getFfmpegLocation();
        }

        Path detectedDirectory = defaultFfmpegDirectory.toAbsolutePath().normalize();
        if (Files.isDirectory(detectedDirectory) && Files.exists(detectedDirectory.resolve("ffmpeg.exe"))) {
            return detectedDirectory.toString();
        }
        return null;
    }

    private Path prepareAudioAsset(
            String normalizedUrl,
            String videoId,
            Path requestDirectory,
            String ytDlpCommand,
            String ffmpegLocation,
            Path videoPath) {
        String ffmpegExecutable = resolveFfmpegExecutable(ffmpegLocation);
        if (StringUtils.hasText(ffmpegExecutable)) {
            log.info(
                    "检测到本地 ffmpeg，优先从视频直接提取音频，视频ID={}, ffmpeg={}",
                    videoId,
                    ffmpegExecutable);
            try {
                return extractAudioFromVideo(videoId, requestDirectory, videoPath, ffmpegExecutable);
            } catch (DownloadFailedException exception) {
                log.warn(
                        "本地 ffmpeg 提取音频失败，回退到 yt-dlp 音频下载，视频ID={}",
                        videoId,
                        exception);
                deleteMatchingFiles(requestDirectory, AUDIO_PREFIX + "*");
            }
        }

        log.info(
                "本地 ffmpeg 音频提取不可用，改为 yt-dlp 音频下载，视频ID={}",
                videoId);
        return downloadRequiredAsset(buildAudioCommand(normalizedUrl, requestDirectory, ffmpegLocation, ytDlpCommand));
    }

    private String resolveFfmpegExecutable(String ffmpegLocation) {
        if (!StringUtils.hasText(ffmpegLocation)) {
            return null;
        }

        Path configuredPath = Paths.get(ffmpegLocation).toAbsolutePath().normalize();
        if (Files.isDirectory(configuredPath)) {
            Path windowsExecutable = configuredPath.resolve("ffmpeg.exe");
            if (Files.exists(windowsExecutable)) {
                return windowsExecutable.toString();
            }

            Path unixExecutable = configuredPath.resolve("ffmpeg");
            if (Files.exists(unixExecutable)) {
                return unixExecutable.toString();
            }
            return null;
        }

        if (Files.exists(configuredPath)) {
            return configuredPath.toString();
        }

        Path fileName = configuredPath.getFileName();
        if (fileName == null) {
            return null;
        }

        String normalizedName = fileName.toString().toLowerCase(Locale.ROOT);
        if ("ffmpeg".equals(normalizedName) || "ffmpeg.exe".equals(normalizedName)) {
            return ffmpegLocation;
        }
        return null;
    }

    private Path downloadRequiredAsset(List<String> command) {
        ProcessResult result = runCommand(command);
        if (result.getExitCode() != 0) {
            throw new DownloadFailedException(buildFailureMessage(result.getStderr(), result.getStdout()));
        }
        return Paths.get(extractFilePath(result.getStdout()));
    }

    private Path extractAudioFromVideo(String videoId, Path requestDirectory, Path videoPath, String ffmpegExecutable) {
        Path audioPath = requestDirectory.resolve(AUDIO_FILE_NAME);
        ProcessResult result = runCommand(buildAudioExtractCommand(videoPath, audioPath, ffmpegExecutable), "ffmpeg");
        if (result.getExitCode() != 0) {
            throw new DownloadFailedException(buildFailureMessage("ffmpeg", result.getStderr(), result.getStdout()));
        }
        if (!Files.exists(audioPath)) {
            throw new DownloadFailedException("ffmpeg did not return the extracted audio file");
        }
        log.info("已从视频中提取音频，视频ID={}, 音频文件={}", videoId, audioPath);
        return audioPath;
    }

    private AssetDownloadResponse buildAssetResponse(String videoId, String assetType, Path path, String message) {
        return AssetDownloadResponse.available(
                path.getFileName().toString(),
                "/api/youtube/files/" + videoId + "/" + assetType,
                message);
    }

    private Path requireAsset(Path requestDirectory, String filePattern) {
        Path filePath = findFirstMatchingFile(requestDirectory, filePattern);
        if (filePath == null || !Files.exists(filePath)) {
            throw new IllegalArgumentException("requested asset does not exist");
        }
        return filePath;
    }

    private Path findFirstMatchingFile(Path directory, String filePattern) {
        if (!Files.isDirectory(directory)) {
            return null;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, filePattern)) {
            for (Path path : stream) {
                return path;
            }
            return null;
        } catch (IOException exception) {
            throw new DownloadFailedException("Failed to inspect request directory", exception);
        }
    }

    private void deleteMatchingFiles(Path directory, String filePattern) {
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, filePattern)) {
            for (Path path : stream) {
                Files.deleteIfExists(path);
            }
        } catch (IOException exception) {
            throw new DownloadFailedException("Failed to clean request directory", exception);
        }
    }

    private ProcessResult runCommand(List<String> command) {
        return runCommand(command, "yt-dlp");
    }

    private ProcessResult runCommand(List<String> command, String commandName) {
        long commandStartNanos = System.nanoTime();
        try {
            log.info("开始执行{}命令：{}", commandName, command);
            ProcessResult result = commandExecutor.execute(command, Duration.ofSeconds(properties.getTimeoutSeconds()));
            log.info("{}命令执行完成，退出码={}，耗时={}", commandName, result.getExitCode(), formatElapsed(commandStartNanos));
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.error("{}命令执行被中断，命令={}，已耗时={}", commandName, command, formatElapsed(commandStartNanos), exception);
            throw new DownloadFailedException("Failed to execute " + commandName + " command", exception);
        } catch (IOException exception) {
            log.error("{}命令执行发生I/O异常，命令={}，已耗时={}", commandName, command, formatElapsed(commandStartNanos), exception);
            throw new DownloadFailedException("Failed to execute " + commandName + " command", exception);
        } catch (TimeoutException exception) {
            log.error("{}命令执行超时，命令={}，已耗时={}", commandName, command, formatElapsed(commandStartNanos), exception);
            throw new DownloadFailedException(commandName + " execution timed out", exception);
        }
    }

    private String formatElapsed(long startNanos) {
        long elapsedMillis = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        if (elapsedMillis < 1_000L) {
            return elapsedMillis + "毫秒";
        }
        return String.format(Locale.ROOT, "%.3f秒(%d毫秒)", elapsedMillis / 1000.0d, elapsedMillis);
    }

    private String extractFilePath(String stdout) {
        if (!StringUtils.hasText(stdout)) {
            throw new DownloadFailedException("yt-dlp did not return the downloaded file path");
        }

        String[] lines = stdout.split("\\R");
        for (int index = lines.length - 1; index >= 0; index--) {
            if (StringUtils.hasText(lines[index])) {
                return lines[index].trim();
            }
        }
        throw new DownloadFailedException("yt-dlp did not return the downloaded file path");
    }

    private String buildFailureMessage(String stderr, String stdout) {
        return buildFailureMessage("yt-dlp", stderr, stdout);
    }

    private String buildFailureMessage(String commandName, String stderr, String stdout) {
        String details = StringUtils.hasText(stderr)
                ? stderr.trim()
                : (StringUtils.hasText(stdout) ? stdout.trim() : "");
        if (!StringUtils.hasText(details)) {
            return commandName + " command failed";
        }
        return commandName + " command failed: " + details;
    }
}
