package com.example.youtobedl.command;

import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class ProcessBuilderCommandExecutor implements CommandExecutor {

    @Override
    public ProcessResult execute(List<String> command, Duration timeout)
            throws IOException, InterruptedException, TimeoutException {
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        addBundledFfmpegToPath(processBuilder);
        Process process = processBuilder.start();
        CompletableFuture<String> stdoutFuture = readStreamAsync(process.getInputStream());
        CompletableFuture<String> stderrFuture = readStreamAsync(process.getErrorStream());

        boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new TimeoutException("Command timed out after " + timeout.getSeconds() + " seconds");
        }

        int exitCode = process.exitValue();
        return new ProcessResult(exitCode, join(stdoutFuture), join(stderrFuture));
    }

    private CompletableFuture<String> readStreamAsync(InputStream inputStream) {
        return CompletableFuture.supplyAsync(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
                StringBuilder builder = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    builder.append(line).append(System.lineSeparator());
                }
                return builder.toString();
            } catch (IOException exception) {
                throw new IllegalStateException("Failed to read process stream", exception);
            }
        });
    }

    private String join(CompletableFuture<String> future) throws IOException {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading process output", exception);
        } catch (ExecutionException exception) {
            throw new IOException("Failed to read process output", exception);
        }
    }

    private void addBundledFfmpegToPath(ProcessBuilder processBuilder) {
        Path ffmpegDirectory = Paths.get("tools", "ffmpeg", "bin").toAbsolutePath().normalize();
        if (!Files.isDirectory(ffmpegDirectory)) {
            return;
        }
        Map<String, String> environment = processBuilder.environment();
        String currentPath = environment.get("Path");
        String pathKey = "Path";
        if (currentPath == null) {
            currentPath = environment.get("PATH");
            pathKey = "PATH";
        }
        String newPath = ffmpegDirectory.toString();
        if (currentPath != null && currentPath.length() > 0) {
            newPath = newPath + System.getProperty("path.separator") + currentPath;
        }
        environment.put(pathKey, newPath);
    }
}
