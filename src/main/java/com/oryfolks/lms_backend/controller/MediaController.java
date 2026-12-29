package com.oryfolks.lms_backend.controller;

import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.model.GetObjectRequest;
import com.amazonaws.services.s3.model.S3Object;
import com.amazonaws.services.s3.model.S3ObjectInputStream;
import com.oryfolks.lms_backend.config.S3Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@RestController
@RequestMapping("/media")
public class MediaController {

    private final S3Config s3Config;

    @Value("${aws.s3.bucket-name}")
    private String bucketName;

    public MediaController(S3Config s3Config) {
        this.s3Config = s3Config;
    }

    @GetMapping("/**")
    public ResponseEntity<StreamingResponseBody> streamMedia(
            HttpServletRequest request,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) {

        String path = request.getRequestURI();
        String key = path.substring(path.indexOf("/media/") + 7);
        if (key.startsWith("/")) {
            key = key.substring(1);
        }

        // 1. Fetch from MinIO (Primary central storage)
        try {
            return fetchAndStreamFromS3(key, rangeHeader);
        } catch (Exception s3Ex) {
            System.err.println("[MediaController] MinIO stream failed for key '" + key + "': " + s3Ex.getMessage() + ". Retrying with refreshed client...");
            try {
                s3Config.refreshWorkingClient();
                return fetchAndStreamFromS3(key, rangeHeader);
            } catch (Exception retryEx) {
                System.err.println("[MediaController] MinIO retry also failed for key '" + key + "': " + retryEx.getMessage());
            }
        }

        // 2. Check if the media exists in local fallback storage
        try {
            Path localPath = Paths.get("uploads", key);
            if (Files.exists(localPath) && !Files.isDirectory(localPath)) {
                return streamLocalFile(localPath, key, rangeHeader);
            }
        } catch (Exception e) {
            System.err.println("[MediaController] Local fallback check error: " + e.getMessage());
        }

        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }

    private ResponseEntity<StreamingResponseBody> fetchAndStreamFromS3(String key, String rangeHeader) {
        AmazonS3 client = s3Config.getWorkingS3Client();
        GetObjectRequest getObjectRequest = new GetObjectRequest(bucketName, key);

        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            String[] ranges = rangeHeader.substring(6).split("-");
            if (ranges.length > 0 && !ranges[0].isBlank()) {
                long start = Long.parseLong(ranges[0].trim());
                long end = ranges.length > 1 && !ranges[1].isBlank() ? Long.parseLong(ranges[1].trim()) : -1;

                if (end != -1) {
                    getObjectRequest.setRange(start, end);
                } else {
                    getObjectRequest.setRange(start);
                }
            }
        }

        S3Object s3Object = client.getObject(getObjectRequest);
        S3ObjectInputStream inputStream = s3Object.getObjectContent();

        long contentLength = s3Object.getObjectMetadata().getContentLength();
        String contentType = s3Object.getObjectMetadata().getContentType();
        if (contentType == null || contentType.equals("application/octet-stream")) {
            if (key.endsWith(".mp4")) contentType = "video/mp4";
            else if (key.endsWith(".webm")) contentType = "video/webm";
            else if (key.endsWith(".mov")) contentType = "video/quicktime";
            else if (key.endsWith(".mkv")) contentType = "video/x-matroska";
            else if (key.endsWith(".jpg") || key.endsWith(".jpeg")) contentType = "image/jpeg";
            else if (key.endsWith(".png")) contentType = "image/png";
            else contentType = "application/octet-stream";
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");

        HttpStatus status = HttpStatus.OK;

        if (rangeHeader != null) {
            status = HttpStatus.PARTIAL_CONTENT;
            headers.set(HttpHeaders.CONTENT_LENGTH, String.valueOf(contentLength));
            if (s3Object.getObjectMetadata().getRawMetadata().containsKey("Content-Range")) {
                headers.set(HttpHeaders.CONTENT_RANGE, String.valueOf(s3Object.getObjectMetadata().getRawMetadata().get("Content-Range")));
            }
        } else {
            headers.set(HttpHeaders.CONTENT_LENGTH, String.valueOf(contentLength));
        }

        StreamingResponseBody responseBody = outputStream -> {
            try (S3Object obj = s3Object; InputStream is = inputStream) {
                byte[] buffer = new byte[16384];
                int bytesRead;
                while ((bytesRead = is.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                }
                outputStream.flush();
            }
        };

        return new ResponseEntity<>(responseBody, headers, status);
    }

    private ResponseEntity<StreamingResponseBody> streamLocalFile(Path filePath, String key, String rangeHeader) {
        try {
            File file = filePath.toFile();
            long fileLength = file.length();
            long start = 0;
            long end = fileLength - 1;

            HttpStatus status = HttpStatus.OK;
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");

            String contentType = Files.probeContentType(filePath);
            if (contentType == null || contentType.equals("application/octet-stream")) {
                if (key.endsWith(".mp4")) contentType = "video/mp4";
                else if (key.endsWith(".webm")) contentType = "video/webm";
                else if (key.endsWith(".mov")) contentType = "video/quicktime";
                else if (key.endsWith(".mkv")) contentType = "video/x-matroska";
                else if (key.endsWith(".jpg") || key.endsWith(".jpeg")) contentType = "image/jpeg";
                else if (key.endsWith(".png")) contentType = "image/png";
                else if (contentType == null) contentType = "application/octet-stream";
            }
            headers.set(HttpHeaders.CONTENT_TYPE, contentType);

            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                String[] ranges = rangeHeader.substring(6).split("-");
                try {
                    start = Long.parseLong(ranges[0]);
                    if (ranges.length > 1 && !ranges[1].isBlank()) {
                        end = Long.parseLong(ranges[1]);
                    }
                } catch (NumberFormatException ignored) {}

                if (start > end || start >= fileLength) {
                    return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                            .header(HttpHeaders.CONTENT_RANGE, "bytes */" + fileLength)
                            .build();
                }
                end = Math.min(end, fileLength - 1);
                status = HttpStatus.PARTIAL_CONTENT;
                headers.set(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + fileLength);
            }

            long rangeLength = end - start + 1;
            headers.set(HttpHeaders.CONTENT_LENGTH, String.valueOf(rangeLength));

            final long finalStart = start;
            final long finalRangeLength = rangeLength;

            StreamingResponseBody responseBody = outputStream -> {
                try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                    raf.seek(finalStart);
                    byte[] buffer = new byte[16384];
                    long remaining = finalRangeLength;
                    while (remaining > 0) {
                        int toRead = (int) Math.min(buffer.length, remaining);
                        int bytesRead = raf.read(buffer, 0, toRead);
                        if (bytesRead == -1) break;
                        outputStream.write(buffer, 0, bytesRead);
                        remaining -= bytesRead;
                    }
                    outputStream.flush();
                } catch (java.io.IOException ignored) {
                    // Client closed or seeked
                }
            };

            return new ResponseEntity<>(responseBody, headers, status);

        } catch (Exception e) {
            System.err.println("[MediaController] Error streaming local file: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
    }
}
