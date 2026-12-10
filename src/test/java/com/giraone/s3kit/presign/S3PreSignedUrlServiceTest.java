package com.giraone.s3kit.presign;

import com.giraone.s3kit.S3MockTestContainer;
import com.giraone.s3kit.S3Service;
import com.giraone.s3kit.S3ServiceAwsSdkImpl;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class S3PreSignedUrlServiceTest {

    private static final String BUCKET = "presign-test-bucket";

    private static GenericContainer<?> container;
    private static S3Presigner presigner;
    private static S3Service s3Service;
    private static S3PreSignedUrlService service;

    @BeforeAll
    static void init() {
        container = S3MockTestContainer.create();
        container.start();
        final URI endpoint = URI.create(S3MockTestContainer.endpoint(container));
        final AwsBasicCredentials credentials =
            AwsBasicCredentials.create(S3MockTestContainer.ACCESS_KEY, S3MockTestContainer.SECRET_KEY);
        final S3Client client = S3Client.builder().forcePathStyle(true).region(Region.of("default"))
            .endpointOverride(endpoint).credentialsProvider(() -> credentials).build();
        s3Service = new S3ServiceAwsSdkImpl(client);
        s3Service.createBucket(BUCKET);
        presigner = S3Presigner.builder().region(Region.of("default")).endpointOverride(endpoint)
            .credentialsProvider(() -> credentials)
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build()).build();
        service = new S3PreSignedUrlService(presigner);
    }

    @AfterAll
    static void shutdown() {
        presigner.close();
        container.stop();
    }

    @Test
    void getUrlDownloadsObjectWithoutCredentials() throws Exception {
        // arrange
        final byte[] content = "pre-signed get".getBytes(StandardCharsets.UTF_8);
        s3Service.uploadSingleFile(BUCKET, "scope/get.txt", content.length, "text/plain", new ByteArrayInputStream(content));
        // act
        final URI url = service.createPreSignedUrl(BUCKET, "scope/get.txt", PreSignedMethod.GET, Duration.ofMinutes(5), 120);
        final HttpURLConnection connection = (HttpURLConnection) url.toURL().openConnection();
        final int status = connection.getResponseCode();
        final byte[] body = connection.getInputStream().readAllBytes();
        // assert
        assertThat(url.getQuery()).contains("X-Amz-Signature").contains("response-cache-control");
        assertThat(status).isEqualTo(200);
        assertThat(body).isEqualTo(content);
    }

    @Test
    void putUrlUploadsObjectWithoutCredentials() throws Exception {
        // arrange
        final byte[] content = "pre-signed put".getBytes(StandardCharsets.UTF_8);
        // act
        final URI url = service.createPreSignedUrl(BUCKET, "scope/put.txt", PreSignedMethod.PUT, Duration.ofMinutes(5), 0);
        final HttpURLConnection connection = (HttpURLConnection) url.toURL().openConnection();
        connection.setRequestMethod("PUT");
        connection.setDoOutput(true);
        connection.getOutputStream().write(content);
        final int status = connection.getResponseCode();
        // assert
        assertThat(status).isEqualTo(200);
        assertThat(s3Service.headObject(BUCKET, "scope/put.txt")).isEqualTo(200);
    }

    @Test
    void invalidArgumentsAreRejected() {
        // arrange, act, assert
        assertThatThrownBy(() -> service.createPreSignedUrl(BUCKET, "", PreSignedMethod.GET, Duration.ofMinutes(1), 0))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createPreSignedUrl(BUCKET, "k", PreSignedMethod.GET, Duration.ZERO, 0))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
