package com.example.youtobedl.command;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;

public interface CommandExecutor {

    ProcessResult execute(List<String> command, Duration timeout)
            throws IOException, InterruptedException, TimeoutException;
}
