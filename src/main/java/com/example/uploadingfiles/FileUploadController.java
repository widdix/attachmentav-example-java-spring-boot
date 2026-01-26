package com.example.uploadingfiles;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.example.uploadingfiles.attachmentav.AttachmentAVException;
import com.example.uploadingfiles.attachmentav.AttachmentAVService;
import com.example.uploadingfiles.attachmentav.AttachmentAVService.ScanResult;

@Controller
public class FileUploadController {

  private static final int MAX_CONCURRENT_REQUESTS = 3;

  private final AttachmentAVService attachmentAVService;
  private final ExecutorService executorService;

  @Autowired
  public FileUploadController(AttachmentAVService attachmentAVService) {
    this.attachmentAVService = attachmentAVService;
    this.executorService = Executors.newFixedThreadPool(MAX_CONCURRENT_REQUESTS);
  }

  @GetMapping("/")
  public String listUploadedFiles() {
    return "uploadForm";
  }

  @PostMapping("/")
  public String handleFileUpload(@RequestParam("file") MultipartFile file,
      RedirectAttributes redirectAttributes) {

    try {
      ScanResult scanResult = attachmentAVService.scanFile(file);

      if (scanResult.isInfected()) {
        redirectAttributes.addFlashAttribute("message",
            "File " + file.getOriginalFilename() + " is infected: " + scanResult.finding());
        redirectAttributes.addFlashAttribute("error", true);
        return "redirect:/";
      }

      if (scanResult.hasFailed()) {
        redirectAttributes.addFlashAttribute("message",
            "File " + file.getOriginalFilename() + " could not be scanned.");
        redirectAttributes.addFlashAttribute("error", true);
        return "redirect:/";
      }

      redirectAttributes.addFlashAttribute("message",
          "File " + file.getOriginalFilename() + " has been scanned and is clean!");

      return "redirect:/";

    } catch (IOException e) {
      redirectAttributes.addFlashAttribute("message",
          "Failed to read file: " + e.getMessage());
      redirectAttributes.addFlashAttribute("error", true);
      return "redirect:/";
    } catch (Exception e) {
      redirectAttributes.addFlashAttribute("message",
          "Error scanning file: " + e.getMessage());
      redirectAttributes.addFlashAttribute("error", true);
      return "redirect:/";
    }
  }

  @PostMapping("/upload-multiple")
  public String handleMultipleFileUpload(@RequestParam("files") MultipartFile[] files,
      RedirectAttributes redirectAttributes) {

    if (files.length == 0) {
      redirectAttributes.addFlashAttribute("message", "No files selected");
      redirectAttributes.addFlashAttribute("error", true);
      return "redirect:/";
    }

    List<CompletableFuture<FileResult>> futures = new ArrayList<>();

    for (MultipartFile file : files) {
      CompletableFuture<FileResult> future = CompletableFuture.supplyAsync(() -> {
        try {
          ScanResult scanResult = attachmentAVService.scanFile(file);
          return new FileResult(file.getOriginalFilename(), scanResult, null);
        } catch (Exception e) {
          return new FileResult(file.getOriginalFilename(), null, e.getMessage());
        }
      }, executorService);

      futures.add(future);
    }

    CompletableFuture<Void> allFutures = CompletableFuture.allOf(
        futures.toArray(new CompletableFuture[0]));

    try {
      allFutures.join();

      List<String> cleanFiles = new ArrayList<>();
      List<String> infectedFiles = new ArrayList<>();
      List<String> failedFiles = new ArrayList<>();

      for (CompletableFuture<FileResult> future : futures) {
        FileResult result = future.get();
        if (result.error() != null || result.scanResult().hasFailed()) {
          failedFiles.add(result.filename());
        } else if (result.scanResult().isInfected()) {
          infectedFiles.add(result.filename() + " (" + result.scanResult().finding() != null ? result.scanResult().finding() : "unknown" + ")");
        } else {
          cleanFiles.add(result.filename());
        }
      }

      StringBuilder message = new StringBuilder();
      message.append("Scanned ").append(files.length).append(" file(s). ");

      if (!cleanFiles.isEmpty()) {
        message.append("Clean: ").append(cleanFiles.size()).append(". ");
      }
      if (!infectedFiles.isEmpty()) {
        message.append("Infected: ").append(String.join(", ", infectedFiles)).append(". ");
      }
      if (!failedFiles.isEmpty()) {
        message.append("Failed: ").append(String.join(", ", failedFiles)).append(".");
      }

      redirectAttributes.addFlashAttribute("message", message.toString());
      redirectAttributes.addFlashAttribute("error", !infectedFiles.isEmpty() || !failedFiles.isEmpty());

      return "redirect:/";

    } catch (Exception e) {
      redirectAttributes.addFlashAttribute("message",
          "Error scanning files: " + e.getMessage());
      redirectAttributes.addFlashAttribute("error", true);
      return "redirect:/";
    }
  }

  private record FileResult(String filename, ScanResult scanResult, String error) {}

  @ExceptionHandler(AttachmentAVException.class)
  public String handleAttachmentAVException(AttachmentAVException exc,
      RedirectAttributes redirectAttributes) {
    redirectAttributes.addFlashAttribute("message",
        "Error scanning file: " + exc.getMessage());
    redirectAttributes.addFlashAttribute("error", true);
    return "redirect:/";
  }

}
