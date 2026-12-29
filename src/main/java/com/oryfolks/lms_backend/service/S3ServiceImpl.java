package com.oryfolks.lms_backend.service;

import java.io.File;
import java.io.IOException;

import com.oryfolks.lms_backend.config.S3Config;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.model.ObjectMetadata;
import com.amazonaws.services.s3.model.PutObjectRequest;

@Service
public class S3ServiceImpl implements S3Service {

    private static final Logger log = LoggerFactory.getLogger(S3ServiceImpl.class);

    private final S3Config s3Config;

    @Value("${aws.s3.bucket-name}")
    private String bucketName;

    @Value("${aws.s3.endpoint:}")
    private String endpoint;

    public S3ServiceImpl(S3Config s3Config) {
        this.s3Config = s3Config;
    }

    private void ensureBucketExistsAndPolicy(AmazonS3 amazonS3) {
        if (!amazonS3.doesBucketExistV2(bucketName)) {
            log.info("Bucket '{}' does not exist. Creating bucket...", bucketName);
            amazonS3.createBucket(bucketName);
            log.info("Bucket '{}' created successfully.", bucketName);
        } else {
            log.info("Bucket '{}' already exists and is accessible.", bucketName);
        }

        // Set public read bucket policy to allow reading files
        try {
            String policyJson = "{\n" +
                    "  \"Version\": \"2012-10-17\",\n" +
                    "  \"Statement\": [\n" +
                    "    {\n" +
                    "      \"Sid\": \"PublicRead\",\n" +
                    "      \"Effect\": \"Allow\",\n" +
                    "      \"Principal\": \"*\",\n" +
                    "      \"Action\": [\"s3:GetObject\"],\n" +
                    "      \"Resource\": [\"arn:aws:s3:::" + bucketName + "/*\"]\n" +
                    "    }\n" +
                    "  ]\n" +
                    "}";
            amazonS3.setBucketPolicy(bucketName, policyJson);
            log.info("Bucket policy set for '{}'.", bucketName);
        } catch (Exception ex) {
            log.warn("Could not set bucket policy (may not be supported or allowed): {}", ex.getMessage());
        }
    }

    @PostConstruct
    public void initBucket() {
        try {
            ensureBucketExistsAndPolicy(s3Config.getWorkingS3Client());
        } catch (Exception e) {
            log.error("Error verifying/creating S3/MinIO bucket '{}': {}", bucketName, e.getMessage());
        }
    }

    @Override
    public String uploadFile(MultipartFile file, String key) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Cannot upload empty file");
        }

        File tempFile = null;
        try {
            AmazonS3 amazonS3 = s3Config.getWorkingS3Client();

            // Ensure bucket exists before upload
            try {
                if (!amazonS3.doesBucketExistV2(bucketName)) {
                    ensureBucketExistsAndPolicy(amazonS3);
                }
            } catch (Exception e) {
                log.warn("Pre-upload bucket check warning for '{}': {}", bucketName, e.getMessage());
            }

            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(file.getSize());
            if (file.getContentType() != null) {
                metadata.setContentType(file.getContentType());
            }

            // Stream to a temp file on disk so AWS SDK doesn't exhaust JVM memory on large videos
            String suffix = "";
            String origName = file.getOriginalFilename();
            if (origName != null && origName.contains(".")) {
                suffix = origName.substring(origName.lastIndexOf("."));
            }
            tempFile = File.createTempFile("lms-upload-", suffix);
            file.transferTo(tempFile);

            PutObjectRequest putRequest = new PutObjectRequest(bucketName, key, tempFile)
                    .withMetadata(metadata);

            try {
                amazonS3.putObject(putRequest);
                log.info("Successfully uploaded '{}' directly to MinIO bucket '{}' via endpoint '{}'",
                        key, bucketName, s3Config.getActiveEndpoint());
            } catch (Exception firstAttemptEx) {
                log.warn("First MinIO upload attempt failed for key '{}': {}. Refreshing MinIO client and retrying...",
                        key, firstAttemptEx.getMessage());
                amazonS3 = s3Config.refreshWorkingClient();
                try {
                    if (!amazonS3.doesBucketExistV2(bucketName)) {
                        ensureBucketExistsAndPolicy(amazonS3);
                    }
                } catch (Exception bucketEx) {
                    log.warn("Retry bucket check warning for '{}': {}", bucketName, bucketEx.getMessage());
                }
                amazonS3.putObject(putRequest);
                log.info("Retry SUCCESS: Uploaded '{}' directly to MinIO bucket '{}' via endpoint '{}'",
                        key, bucketName, s3Config.getActiveEndpoint());
            }

            // Always construct canonical public URL so that frontend and clients can reference it
            String publicBase = (endpoint != null && !endpoint.trim().isEmpty()) ? endpoint.trim() : "http://49.205.66.47:9000";
            if (!publicBase.endsWith("/")) {
                publicBase += "/";
            }
            return publicBase + bucketName + "/" + key;

        } catch (Exception s3Ex) {
            log.error("================================================================================");
            log.error("CRITICAL: S3/MinIO upload FAILED for key '{}'. Error: {}", key, s3Ex.getMessage(), s3Ex);
            log.error("Active MinIO endpoint attempted: {}", s3Config.getActiveEndpoint());
            log.error("================================================================================");

            try {
                java.nio.file.Path localPath = java.nio.file.Paths.get("uploads", key);
                java.nio.file.Files.createDirectories(localPath.getParent());

                if (tempFile != null && tempFile.exists()) {
                    java.nio.file.Files.copy(tempFile.toPath(), localPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } else {
                    file.transferTo(localPath.toFile());
                }

                log.info("Emergency copy saved to local fallback storage: {}", localPath.toAbsolutePath());
            } catch (Exception localEx) {
                log.error("Local disk emergency copy also failed: {}", localEx.getMessage());
            }

            throw new RuntimeException("Failed to upload file to MinIO storage: " + s3Ex.getMessage(), s3Ex);
        } finally {
            if (tempFile != null && tempFile.exists()) {
                try {
                    tempFile.delete();
                } catch (Exception ignored) {}
            }
        }
    }
}
