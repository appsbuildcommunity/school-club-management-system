package com.appsBuild.club_management_system.service.storage;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.appsBuild.club_management_system.exception.ApplicationException;
import com.appsBuild.club_management_system.service.ClubAccessService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class S3ObjectVerificationServiceTest {

  @Mock private S3ObjectStorageService storage;
  @Mock private ProfilePictureService profilePictureService;
  @Mock private AttachmentService attachmentService;
  @Mock private ClubAccessService clubAccessService;

  @InjectMocks private S3ObjectVerificationService verificationService;

  @Test
  void verifyAndSave_missingObject_returnsFalse() {
    when(clubAccessService.isAdmin()).thenReturn(true);
    when(storage.objectExists("users/1/pic.png")).thenReturn(false);

    assertFalse(verificationService.verifyAndSave("users/1/pic.png"));
    verifyNoInteractions(profilePictureService, attachmentService);
  }

  @Test
  void verifyAndSave_userProfile_savesPicture() {
    when(clubAccessService.isAdmin()).thenReturn(true);
    when(storage.objectExists("users/1/pic.png")).thenReturn(true);

    assertTrue(verificationService.verifyAndSave("users/1/pic.png"));
    verify(profilePictureService).handleUpload("users/1/pic.png");
  }

  @Test
  void verifyAndSave_eventAttachment_savesAttachment() {
    when(clubAccessService.isAdmin()).thenReturn(true);
    when(storage.objectExists("clubs/1/events/2/a.png")).thenReturn(true);

    assertTrue(verificationService.verifyAndSave("clubs/1/events/2/a.png"));
    verify(attachmentService).handleUpload("clubs/1/events/2/a.png");
  }

  @Test
  void verifyAndSave_unauthorizedUserProfile_throwsAccessDenied() {
    when(clubAccessService.isAdmin()).thenReturn(false);
    when(clubAccessService.isSelf(1L)).thenReturn(false);

    assertThrows(
        AccessDeniedException.class, () -> verificationService.verifyAndSave("users/1/pic.png"));
  }

  @Test
  void verifyAndSave_unauthorizedClubProfile_throwsAccessDenied() {
    when(clubAccessService.isAdmin()).thenReturn(false);
    when(clubAccessService.hasEndpoint(1L, "manage_club_profile_picture")).thenReturn(false);

    assertThrows(
        AccessDeniedException.class,
        () -> verificationService.verifyAndSave("clubs/1/logo.png"));
  }

  @Test
  void verifyAndSave_clubProfileWithGrant_savesPicture() {
    when(clubAccessService.isAdmin()).thenReturn(false);
    when(clubAccessService.hasEndpoint(1L, "manage_club_profile_picture")).thenReturn(true);
    when(storage.objectExists("clubs/1/logo.png")).thenReturn(true);

    assertTrue(verificationService.verifyAndSave("clubs/1/logo.png"));
    verify(profilePictureService).handleUpload("clubs/1/logo.png");
  }

  @Test
  void verifyAndSave_unknownKey_throwsApplicationException() {
    assertThrows(
        ApplicationException.class, () -> verificationService.verifyAndSave("unknown/key"));
  }

  @Test
  void verifyAndUpdate_mismatchedOwners_throwsApplicationException() {
    assertThrows(
        ApplicationException.class,
        () ->
            verificationService.verifyAndUpdate(
                "users/1/old.png", "users/2/new.png"));
  }

  @Test
  void verifyAndUpdate_success_updatesPicture() {
    when(clubAccessService.isAdmin()).thenReturn(true);
    when(storage.objectExists("users/1/new.png")).thenReturn(true);

    assertTrue(
        verificationService.verifyAndUpdate("users/1/old.png", "users/1/new.png"));
    verify(profilePictureService).handleUpdate("users/1/old.png", "users/1/new.png");
  }

  @Test
  void verifyAndUpdate_missingNewObject_returnsFalse() {
    when(clubAccessService.isAdmin()).thenReturn(true);
    when(storage.objectExists("users/1/new.png")).thenReturn(false);

    assertFalse(
        verificationService.verifyAndUpdate("users/1/old.png", "users/1/new.png"));
    verifyNoInteractions(profilePictureService);
  }
}
