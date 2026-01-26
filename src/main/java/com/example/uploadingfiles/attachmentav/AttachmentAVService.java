package com.example.uploadingfiles.attachmentav;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AttachmentAVService {

  private final RestClient restClient;
  private final String apiKey;

  public AttachmentAVService(
      RestClient.Builder restClientBuilder,
      @Value("${attachmentav.api-key}") String apiKey) {
    this.restClient = restClientBuilder
        .baseUrl("https://eu.developer.attachmentav.com")
        .build();
    this.apiKey = apiKey;
  }

  public ScanResult scanFile(MultipartFile file) throws IOException {
    byte[] fileBytes = file.getBytes();

    ScanResponse response = restClient.post()
        .uri("/v1/scan/sync/binary")
        .header("x-api-key", apiKey)
        .header("Content-Length", String.valueOf(fileBytes.length))
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .body(fileBytes)
        .retrieve()
        // compare 
        .body(ScanResponse.class);

    if (response == null) {
      throw new AttachmentAVException("No response received from AttachmentAV API");
    }

    return new ScanResult(response.status(), response.finding());
  }

  public record ScanResponse(String status, String finding) {}

  public record ScanResult(String status, String finding) {
    public boolean isInfected() {
      return "infected".equals(status);
    }

    public boolean isClean() {
      return "clean".equals(status);
    }

    public boolean hasFailed() {
      return "no".equals(status);
    }
  }
}
