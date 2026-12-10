package com.giraone.s3kit.presign;

import com.giraone.s3kit.exceptions.S3CallFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;

/**
 * Creates pre-signed URLs, so clients can download or upload objects directly from/to S3 without credentials.
 * Signing is done locally, no S3 call is made.
 */
public class S3PreSignedUrlService {

    private static final Logger LOGGER = LoggerFactory.getLogger(S3PreSignedUrlService.class);

    private final S3Presigner presigner;

    public S3PreSignedUrlService(final S3Presigner presigner) {
        this.presigner = presigner;
    }

    /**
     * @param bucketName          the bucket
     * @param key                 the object key
     * @param method              GET (download) or PUT (upload)
     * @param validity            how long the URL is valid
     * @param cacheControlSeconds for GET only: if greater than 0, S3 answers with "Cache-Control: max-age=n"
     * @return the pre-signed URL
     */
    public URI createPreSignedUrl(
        final String bucketName, final String key, final PreSignedMethod method,
        final Duration validity, final int cacheControlSeconds) {

        if (bucketName == null || bucketName.isEmpty()) {
            throw new IllegalArgumentException("bucketName may not be null or empty!");
        }
        if (key == null || key.isEmpty()) {
            throw new IllegalArgumentException("key may not be null or empty!");
        }
        if (method == null) {
            throw new IllegalArgumentException("method may not be null!");
        }
        if (validity == null || validity.isNegative() || validity.isZero()) {
            throw new IllegalArgumentException("validity must be positive!");
        }
        try {
            final URI uri;
            if (method == PreSignedMethod.PUT) {
                final PutObjectRequest request = PutObjectRequest.builder().bucket(bucketName).key(key).build();
                uri = presigner.presignPutObject(PutObjectPresignRequest.builder()
                    .signatureDuration(validity).putObjectRequest(request).build()).url().toURI();
            } else {
                final GetObjectRequest.Builder request = GetObjectRequest.builder().bucket(bucketName).key(key);
                if (cacheControlSeconds > 0) {
                    request.responseCacheControl("max-age=" + cacheControlSeconds);
                }
                uri = presigner.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(validity).getObjectRequest(request.build()).build()).url().toURI();
            }
            LOGGER.debug("createPreSignedUrl: {} /{}/{} -> {}", method, bucketName, key, uri);
            return uri;
        } catch (SdkException e) {
            throw new S3CallFailedException(e);
        } catch (URISyntaxException e) {
            throw new S3CallFailedException(500, "Invalid pre-signed URL: " + e.getMessage(), e);
        }
    }
}
