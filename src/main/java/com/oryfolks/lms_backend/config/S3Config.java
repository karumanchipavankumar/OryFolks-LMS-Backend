package com.oryfolks.lms_backend.config;

import com.amazonaws.auth.AWSStaticCredentialsProvider;
import com.amazonaws.auth.BasicAWSCredentials;
import com.amazonaws.client.builder.AwsClientBuilder;
import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.AmazonS3ClientBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

@Configuration
public class S3Config {

    private static final Logger log = LoggerFactory.getLogger(S3Config.class);

    @Value("${aws.access-key}")
    private String accessKey;

    @Value("${aws.secret-key}")
    private String secretKey;

    @Value("${aws.region}")
    private String region;

    @Value("${aws.s3.endpoint}")
    private String endpoint;

    @Value("${aws.s3.internal-endpoint:${AWS_S3_INTERNAL_ENDPOINT:}}")
    private String internalEndpoint;

    @Value("${aws.s3.bucket-name:lms-videos}")
    private String bucketName;

    private volatile String activeEndpoint;
    private volatile AmazonS3 cachedClient;

    @Bean
    public AmazonS3 amazonS3() {
        return getWorkingS3Client();
    }

    public synchronized AmazonS3 getWorkingS3Client() {
        if (cachedClient == null) {
            refreshWorkingClient();
        }
        return cachedClient;
    }

    public synchronized AmazonS3 refreshWorkingClient() {
        if (endpoint == null || endpoint.trim().isEmpty()) {
            BasicAWSCredentials credentials = new BasicAWSCredentials(accessKey, secretKey);
            com.amazonaws.ClientConfiguration clientConfig = new com.amazonaws.ClientConfiguration();
            clientConfig.setConnectionTimeout(5000);
            clientConfig.setSocketTimeout(300000);
            clientConfig.setMaxErrorRetry(3);

            cachedClient = AmazonS3ClientBuilder.standard()
                    .withRegion(region)
                    .withCredentials(new AWSStaticCredentialsProvider(credentials))
                    .withClientConfiguration(clientConfig)
                    .build();
            activeEndpoint = null;
            return cachedClient;
        }

        String resolved = resolveWorkingEndpoint(internalEndpoint, endpoint);
        this.activeEndpoint = resolved;
        this.cachedClient = buildClientForEndpoint(resolved);
        log.info("[S3Config] Initialized AmazonS3 client pointing to working endpoint: {}", resolved);
        return cachedClient;
    }

    public String getActiveEndpoint() {
        if (activeEndpoint == null) {
            getWorkingS3Client();
        }
        return activeEndpoint;
    }

    private AmazonS3 buildClientForEndpoint(String endpointToUse) {
        return buildClientForEndpoint(endpointToUse, 5000, 3);
    }

    private AmazonS3 buildClientForEndpoint(String endpointToUse, int connectionTimeoutMs, int maxRetries) {
        BasicAWSCredentials credentials = new BasicAWSCredentials(accessKey, secretKey);

        com.amazonaws.ClientConfiguration clientConfig = new com.amazonaws.ClientConfiguration();
        clientConfig.setConnectionTimeout(connectionTimeoutMs);
        clientConfig.setSocketTimeout(300000);   // 5m socket timeout
        clientConfig.setMaxErrorRetry(maxRetries);

        return AmazonS3ClientBuilder.standard()
                .withEndpointConfiguration(
                        new AwsClientBuilder.EndpointConfiguration(endpointToUse, region))
                .withCredentials(new AWSStaticCredentialsProvider(credentials))
                .withClientConfiguration(clientConfig)
                .withPathStyleAccessEnabled(true)
                .withPayloadSigningEnabled(false)
                .withChunkedEncodingDisabled(true)
                .build();
    }

    public String resolveWorkingEndpoint(String internal, String configured) {
        int defaultPort = 9000;
        if (configured != null && !configured.isBlank()) {
            try {
                URI uri = URI.create(configured.trim());
                if (uri.getPort() > 0) defaultPort = uri.getPort();
            } catch (Exception ignored) {}
        }
        final int port = defaultPort;

        List<String> priorityCandidates = new ArrayList<>();

        // 1. Explicit internal endpoint (e.g. AWS_S3_INTERNAL_ENDPOINT)
        if (internal != null && !internal.isBlank()) {
            priorityCandidates.add(internal.trim());
        }

        // 2. Docker container names (user-defined bridge / docker-compose networks)
        priorityCandidates.add("http://minio:" + port);
        priorityCandidates.add("http://lms-minio:" + port);
        priorityCandidates.add("http://lms_minio:" + port);
        priorityCandidates.add("http://ory-minio:" + port);
        priorityCandidates.add("http://oryfolks-minio:" + port);
        priorityCandidates.add("http://minio-server:" + port);
        priorityCandidates.add("http://minio-service:" + port);
        priorityCandidates.add("http://s3:" + port);

        // 3. Docker host gateway DNS & host loopback
        priorityCandidates.add("http://host.docker.internal:" + port);
        priorityCandidates.add("http://127.0.0.1:" + port);
        priorityCandidates.add("http://localhost:" + port);

        // 4. Docker host default gateway from /proc/net/route
        String dockerGw = getDockerHostGateway();
        if (dockerGw != null && !dockerGw.isBlank()) {
            priorityCandidates.add("http://" + dockerGw + ":" + port);
        }

        // 5. Kubernetes-native service discovery (only when running inside a k8s pod)
        if (System.getenv("KUBERNETES_SERVICE_HOST") != null) {
            for (Map.Entry<String, String> env : System.getenv().entrySet()) {
                String k = env.getKey();
                String v = env.getValue();
                if (v != null && !v.isBlank() && k.endsWith("_SERVICE_HOST")) {
                    String upper = k.toUpperCase();
                    if (upper.contains("MINIO") || upper.contains("S3") || upper.contains("STORAGE") || upper.contains("OBJECT")) {
                        String prefix = k.substring(0, k.length() - "_SERVICE_HOST".length());
                        String svcPortStr = System.getenv(prefix + "_SERVICE_PORT");
                        int svcPort = port;
                        if (svcPortStr != null && svcPortStr.matches("\\d+")) {
                            int parsed = Integer.parseInt(svcPortStr);
                            if (parsed != 9001) svcPort = parsed;
                        }
                        priorityCandidates.add("http://" + v.trim() + ":" + svcPort);
                        priorityCandidates.add("http://" + v.trim() + ":" + port);
                    }
                }
            }
            String[] k8sServices = {"minio", "minio-service", "lms-minio", "ory-minio", "oryfolks-minio", "minio-hl", "s3"};
            String[] k8sNamespaces = {"default", "minio", "minio-system", "minio-operator", "storage", "lms", "oryfolks", "oryskillset", "proctoring", "infra", "apps", "prod"};
            for (String svc : k8sServices) {
                for (String ns : k8sNamespaces) {
                    String host = svc + "." + ns + ".svc.cluster.local";
                    if (isDnsResolvable(host)) {
                        priorityCandidates.add("http://" + host + ":" + port);
                    }
                }
            }
        }

        // Check high-priority explicit / DNS / gateway endpoints first
        Set<String> uniquePriority = new LinkedHashSet<>(priorityCandidates);
        log.info("[S3Config] Probing priority MinIO candidates: {}", uniquePriority);
        for (String candidate : uniquePriority) {
            if (isWorkingMinioEndpoint(candidate, 1500)) {
                log.info("[S3Config] SUCCESS: Verified working MinIO endpoint: {}", candidate);
                return candidate;
            }
        }

        // 5. Parallel scan across ARP neighbors, container subnets (.1..30), and standard Docker bridge subnets (172.17..21.0.1..20)
        Set<String> scanCandidates = new LinkedHashSet<>();
        for (String arpIp : getArpNeighbors()) {
            scanCandidates.add("http://" + arpIp + ":" + port);
        }
        for (String subnet : getContainerSubnetPrefixes()) {
            for (int i = 1; i <= 30; i++) {
                scanCandidates.add("http://" + subnet + i + ":" + port);
            }
        }
        for (int b = 17; b <= 21; b++) {
            for (int i = 1; i <= 20; i++) {
                scanCandidates.add("http://172." + b + ".0." + i + ":" + port);
            }
        }
        scanCandidates.removeAll(uniquePriority);

        List<String> openInternal = findOpenTcpEndpoints(scanCandidates, 350);
        if (!openInternal.isEmpty()) {
            log.info("[S3Config] Found open port {} on internal candidates: {}", port, openInternal);
            for (String candidate : openInternal) {
                if (isWorkingMinioEndpoint(candidate, 1500)) {
                    log.info("[S3Config] SUCCESS: Verified working MinIO endpoint: {}", candidate);
                    return candidate;
                }
            }
        }

        // 6. Configured public endpoint (e.g. http://49.205.66.47:9000)
        if (configured != null && !configured.isBlank()) {
            String trimmedConfigured = configured.trim();
            if (isWorkingMinioEndpoint(trimmedConfigured, 2000)) {
                log.info("[S3Config] SUCCESS: Verified working configured MinIO endpoint: {}", trimmedConfigured);
                return trimmedConfigured;
            }
        }

        String fallback = (configured != null && !configured.isBlank()) ? configured.trim() : "http://49.205.66.47:" + port;
        log.warn("[S3Config] No internal MinIO endpoint responded. Using fallback: {}", fallback);
        return fallback;
    }

    private boolean isDnsResolvable(String host) {
        try {
            InetAddress.getByName(host);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private List<String> findOpenTcpEndpoints(Collection<String> endpoints, int timeoutMs) {
        if (endpoints == null || endpoints.isEmpty()) return Collections.emptyList();
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(endpoints.size(), 32));
        List<String> open = new CopyOnWriteArrayList<>();
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (String ep : endpoints) {
            futures.add(CompletableFuture.runAsync(() -> {
                if (isTcpPortOpen(ep, timeoutMs)) {
                    open.add(ep);
                }
            }, executor));
        }
        try {
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).get(2500, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
        } finally {
            executor.shutdownNow();
        }
        return open;
    }

    private boolean isTcpPortOpen(String endpointUrl, int timeoutMs) {
        try {
            URI uri = URI.create(endpointUrl.trim());
            String host = uri.getHost();
            if (host == null || host.isBlank()) return false;
            int port = uri.getPort();
            if (port <= 0) {
                port = "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
            }
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, port), timeoutMs);
                return true;
            }
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isWorkingMinioEndpoint(String endpointUrl, int connectTimeoutMs) {
        if (endpointUrl == null || endpointUrl.isBlank()) return false;
        try {
            // Pre-check TCP port reachability so closed/firewalled hosts fail quickly
            if (!isTcpPortOpen(endpointUrl, Math.max(connectTimeoutMs, 500))) {
                return false;
            }

            // First: HTTP probe directly to /minio/health/live or MinIO/S3 response headers
            if (!isMinioHttp(endpointUrl, Math.max(connectTimeoutMs, 1500))) {
                return false;
            }

            // Second: Verify MinIO S3 API credentials and bucket accessibility
            try {
                AmazonS3 testClient = buildClientForEndpoint(endpointUrl.trim(), Math.max(connectTimeoutMs, 2000), 0);
                testClient.doesBucketExistV2(bucketName);
                return true;
            } catch (com.amazonaws.services.s3.model.AmazonS3Exception s3Ex) {
                // Only accept genuine S3 XML responses (with an S3 requestId), never arbitrary HTTP 400/403 from other services
                String reqId = s3Ex.getRequestId();
                if (reqId != null && !reqId.isBlank()) {
                    log.warn("[S3Config] MinIO S3 responded at '{}' with errorCode='{}' (status={}): {}",
                            endpointUrl, s3Ex.getErrorCode(), s3Ex.getStatusCode(), s3Ex.getMessage());
                    return s3Ex.getStatusCode() != 403;
                }
                log.warn("[S3Config] Non-S3 error response from '{}': {}", endpointUrl, s3Ex.getMessage());
                return false;
            } catch (Exception ex) {
                log.warn("[S3Config] S3 client check failed for '{}': {}", endpointUrl, ex.getMessage());
                return false;
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    public boolean isMinioHttp(String endpointUrl, int timeoutMs) {
        if (endpointUrl == null || endpointUrl.isBlank()) return false;
        HttpURLConnection conn = null;
        HttpURLConnection rootConn = null;
        try {
            String base = endpointUrl.trim();
            if (base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }

            URL url = URI.create(base + "/minio/health/live").toURL();
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(false);

            int code = conn.getResponseCode();
            String serverHeader = conn.getHeaderField("Server");
            String contentType = conn.getContentType();
            boolean isHtml = contentType != null && contentType.toLowerCase().contains("text/html");

            if ((code == 200 && !isHtml) || (serverHeader != null && serverHeader.toLowerCase().contains("minio"))) {
                return true;
            }

            // Fallback: Check root endpoint strictly for MinIO / S3 headers (never match generic 400/403 from other apps)
            URL rootUrl = URI.create(base + "/").toURL();
            rootConn = (HttpURLConnection) rootUrl.openConnection();
            rootConn.setRequestMethod("GET");
            rootConn.setConnectTimeout(timeoutMs);
            rootConn.setReadTimeout(timeoutMs);
            rootConn.setInstanceFollowRedirects(false);

            rootConn.getResponseCode();
            String rootServer = rootConn.getHeaderField("Server");
            String s3Header = rootConn.getHeaderField("x-amz-request-id");
            String minioDeployment = rootConn.getHeaderField("x-minio-deployment-id");

            return (rootServer != null && rootServer.toLowerCase().contains("minio"))
                    || (s3Header != null && !s3Header.isBlank())
                    || (minioDeployment != null && !minioDeployment.isBlank());

        } catch (Exception ignored) {
            return false;
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Exception ignored) {}
            }
            if (rootConn != null) {
                try { rootConn.disconnect(); } catch (Exception ignored) {}
            }
        }
    }

    private String getDockerHostGateway() {
        try {
            File routeFile = new File("/proc/net/route");
            if (routeFile.exists()) {
                try (BufferedReader reader = new BufferedReader(new FileReader(routeFile))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String[] tokens = line.trim().split("\\s+");
                        if (tokens.length >= 3 && "00000000".equals(tokens[1])) {
                            long gw = Long.parseLong(tokens[2], 16);
                            return String.format("%d.%d.%d.%d", (gw & 0xff), ((gw >> 8) & 0xff), ((gw >> 16) & 0xff), ((gw >> 24) & 0xff));
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private List<String> getContainerSubnetPrefixes() {
        List<String> subnets = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (iface.isLoopback() || !iface.isUp()) continue;
                for (InterfaceAddress addr : iface.getInterfaceAddresses()) {
                    InetAddress inet = addr.getAddress();
                    if (inet instanceof Inet4Address && !inet.isLoopbackAddress()) {
                        String ip = inet.getHostAddress();
                        int lastDot = ip.lastIndexOf('.');
                        if (lastDot > 0) {
                            String prefix = ip.substring(0, lastDot + 1);
                            if (!subnets.contains(prefix)) {
                                subnets.add(prefix);
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return subnets;
    }

    private List<String> getArpNeighbors() {
        List<String> list = new ArrayList<>();
        try {
            File arp = new File("/proc/net/arp");
            if (arp.exists()) {
                try (BufferedReader reader = new BufferedReader(new FileReader(arp))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String[] tokens = line.trim().split("\\s+");
                        if (tokens.length >= 1 && tokens[0].matches("^\\d+\\.\\d+\\.\\d+\\.\\d+$")) {
                            list.add(tokens[0]);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return list;
    }
}
