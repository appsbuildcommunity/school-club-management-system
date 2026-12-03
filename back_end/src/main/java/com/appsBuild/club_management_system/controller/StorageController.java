package com.appsBuild.club_management_system.controller;

import com.appsBuild.club_management_system.annotation.Grantable;
import com.appsBuild.club_management_system.dto.s3.S3DownloadResponse;
import com.appsBuild.club_management_system.dto.s3.S3UpdateResponse;
import com.appsBuild.club_management_system.dto.s3.S3UploadResponse;
import com.appsBuild.club_management_system.exception.ApplicationException;
import com.appsBuild.club_management_system.exception.impl.NotFoundException;
import com.appsBuild.club_management_system.model.enums.Category;
import com.appsBuild.club_management_system.service.storage.AttachmentService;
import com.appsBuild.club_management_system.service.storage.ProfilePictureService;
import com.appsBuild.club_management_system.service.storage.S3KeyPatterns;
import com.appsBuild.club_management_system.service.storage.S3ObjectStorageService;
import com.appsBuild.club_management_system.service.storage.S3ObjectVerificationService;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/storage")
@AllArgsConstructor
public class StorageController {

  private final ProfilePictureService profilePictureService;
  private final AttachmentService attachmentService;
  private final S3ObjectVerificationService verificationService;
  private final S3ObjectStorageService storage;

  // ── Upload presigned URLs ───────────────────────────────────────────

  @GetMapping("/upload/clubs/{clubId}/profile-picture")
  @Grantable(
      name = "manage_club_profile_picture",
      description = "Manage a club's profile picture",
      category = Category.MANAGE_CLUBS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_club_profile_picture')")
  public ResponseEntity<S3UploadResponse> getClubProfilePictureUploadUrl(
      @PathVariable Long clubId, @RequestParam("filename") String filename) {
    return ResponseEntity.ok(profilePictureService.requestClubProfilePictureUpload(clubId, filename));
  }

  @GetMapping("/upload/clubs/{clubId}/events/{eventId}/attachments")
  @Grantable(
      name = "manage_event_attachments",
      description = "Manage event attachments",
      category = Category.MANAGE_EVENTS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_event_attachments')")
  public ResponseEntity<S3UploadResponse> getEventAttachmentUploadUrl(
      @PathVariable Long clubId,
      @PathVariable Long eventId,
      @RequestParam("filename") String filename) {
    return ResponseEntity.ok(
        attachmentService.requestEventAttachmentUpload(clubId, eventId, filename));
  }

  @GetMapping("/upload/clubs/{clubId}/posts/{postId}/attachments")
  @Grantable(
      name = "manage_post_attachments",
      description = "Manage post attachments",
      category = Category.MANAGE_POSTS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_post_attachments')")
  public ResponseEntity<S3UploadResponse> getPostAttachmentUploadUrl(
      @PathVariable Long clubId,
      @PathVariable Long postId,
      @RequestParam("filename") String filename) {
    return ResponseEntity.ok(
        attachmentService.requestPostAttachmentUpload(clubId, postId, filename));
  }

  // ── Verify uploads ──────────────────────────────────────────────────

  @PostMapping("/verify")
  @PreAuthorize("isAuthenticated()")
  public ResponseEntity<Void> verifyUpload(@RequestParam("key") String key) {
    if (!verificationService.verifyAndSave(key)) {
      throw new NotFoundException("Uploaded object not found: " + key);
    }
    return ResponseEntity.ok().build();
  }

  @PostMapping("/verify/update")
  @PreAuthorize("isAuthenticated()")
  public ResponseEntity<Void> verifyUpdate(
      @RequestParam("oldKey") String oldKey, @RequestParam("newKey") String newKey) {
    if (!verificationService.verifyAndUpdate(oldKey, newKey)) {
      throw new NotFoundException("Uploaded object not found: " + newKey);
    }
    return ResponseEntity.ok().build();
  }

  // ── Download ────────────────────────────────────────────────────────

  @GetMapping("/download")
  @PreAuthorize("isAuthenticated()")
  public ResponseEntity<S3DownloadResponse> download(@RequestParam("key") String key) {
    if (!isKnownKey(key)) {
      throw new ApplicationException("Unrecognized storage key: " + key);
    }
    return ResponseEntity.ok(new S3DownloadResponse(storage.presignGetUrl(key)));
  }

  // ── Update presigned URLs ───────────────────────────────────────────

  @GetMapping("/update/clubs/{clubId}/profile-picture/{profilePictureId}")
  @Grantable(
      name = "manage_club_profile_picture",
      description = "Manage a club's profile picture",
      category = Category.MANAGE_CLUBS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_club_profile_picture')")
  public ResponseEntity<S3UpdateResponse> getClubProfilePictureUpdateUrl(
      @PathVariable Long clubId,
      @PathVariable Long profilePictureId,
      @RequestParam("filename") String filename) {
    return ResponseEntity.ok(
        profilePictureService.updateClubProfilePicture(clubId, profilePictureId, filename));
  }

  @GetMapping("/update/clubs/{clubId}/events/{eventId}/attachments/{attachmentId}")
  @Grantable(
      name = "manage_event_attachments",
      description = "Manage event attachments",
      category = Category.MANAGE_EVENTS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_event_attachments')")
  public ResponseEntity<S3UpdateResponse> getEventAttachmentUpdateUrl(
      @PathVariable Long clubId,
      @PathVariable Long eventId,
      @PathVariable Long attachmentId,
      @RequestParam("filename") String filename) {
    return ResponseEntity.ok(
        attachmentService.updateEventAttachment(clubId, eventId, attachmentId, filename));
  }

  @GetMapping("/update/clubs/{clubId}/posts/{postId}/attachments/{attachmentId}")
  @Grantable(
      name = "manage_post_attachments",
      description = "Manage post attachments",
      category = Category.MANAGE_POSTS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_post_attachments')")
  public ResponseEntity<S3UpdateResponse> getPostAttachmentUpdateUrl(
      @PathVariable Long clubId,
      @PathVariable Long postId,
      @PathVariable Long attachmentId,
      @RequestParam("filename") String filename) {
    return ResponseEntity.ok(
        attachmentService.updatePostAttachment(clubId, postId, attachmentId, filename));
  }

  // ── Delete ──────────────────────────────────────────────────────────

  @DeleteMapping("/attachments/{attachmentId}")
  @PreAuthorize("isAuthenticated()")
  public ResponseEntity<Void> deleteAttachment(@PathVariable Long attachmentId) {
    attachmentService.deleteAttachment(attachmentId);
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/clubs/profile-picture/{profilePictureId}")
  @Grantable(
      name = "manage_club_profile_picture",
      description = "Manage a club's profile picture",
      category = Category.MANAGE_CLUBS,
      privileged = false)
  @PreAuthorize("isAuthenticated()")
  public ResponseEntity<Void> deleteClubProfilePicture(@PathVariable Long profilePictureId) {
    profilePictureService.deleteClubProfilePicture(profilePictureId);
    return ResponseEntity.noContent().build();
  }

  private boolean isKnownKey(String key) {
    return S3KeyPatterns.isProfilePicture(key) || S3KeyPatterns.isAttachment(key);
  }
}
