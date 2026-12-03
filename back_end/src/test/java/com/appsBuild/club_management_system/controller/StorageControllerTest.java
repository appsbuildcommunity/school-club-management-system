package com.appsBuild.club_management_system.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.appsBuild.club_management_system.dto.s3.S3UpdateResponse;
import com.appsBuild.club_management_system.dto.s3.S3UploadResponse;
import com.appsBuild.club_management_system.service.ClubAccessService;
import com.appsBuild.club_management_system.service.storage.AttachmentService;
import com.appsBuild.club_management_system.service.storage.ProfilePictureService;
import com.appsBuild.club_management_system.service.storage.S3ObjectStorageService;
import com.appsBuild.club_management_system.service.storage.S3ObjectVerificationService;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(StorageController.class)
@AutoConfigureMockMvc(addFilters = false)
@EnableWebSecurity
@EnableMethodSecurity
class StorageControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ProfilePictureService profilePictureService;
  @MockitoBean private AttachmentService attachmentService;
  @MockitoBean private S3ObjectVerificationService verificationService;
  @MockitoBean private S3ObjectStorageService storage;
  @MockitoBean(name = "clubAccess") private ClubAccessService clubAccessService;

  @BeforeEach
  void setUp() {
    authenticate("ADMIN");
  }

  private void authenticate(String... roles) {
    Jwt jwt =
        Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claim("sub", "1")
            .build();
    List<GrantedAuthority> authorities = new ArrayList<>();
    for (String role : roles) {
      authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
    }
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(jwt, authorities));
  }

  // ── Upload presigned URLs ───────────────────────────────────────────

  @Test
  void clubProfilePictureUpload_returns200() throws Exception {
    when(profilePictureService.requestClubProfilePictureUpload(3L, "logo.png"))
        .thenReturn(new S3UploadResponse("https://put", "clubs/3/logo.png"));

    mockMvc
        .perform(
            get("/api/storage/upload/clubs/3/profile-picture").param("filename", "logo.png"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.uploadUrl").value("https://put"))
        .andExpect(jsonPath("$.key").value("clubs/3/logo.png"));
  }

  @Test
  void clubProfilePictureUpload_withGrant_returns200() throws Exception {
    authenticate("USER");
    when(clubAccessService.hasEndpoint(3L, "manage_club_profile_picture")).thenReturn(true);
    when(profilePictureService.requestClubProfilePictureUpload(3L, "logo.png"))
        .thenReturn(new S3UploadResponse("https://put", "clubs/3/logo.png"));

    mockMvc
        .perform(
            get("/api/storage/upload/clubs/3/profile-picture").param("filename", "logo.png"))
        .andExpect(status().isOk());
  }

  @Test
  void clubProfilePictureUpload_asClubPresident_returns200() throws Exception {
    authenticate("USER");
    when(clubAccessService.isPresidentOfClub(3L)).thenReturn(true);
    when(profilePictureService.requestClubProfilePictureUpload(3L, "logo.png"))
        .thenReturn(new S3UploadResponse("https://put", "clubs/3/logo.png"));

    mockMvc
        .perform(
            get("/api/storage/upload/clubs/3/profile-picture").param("filename", "logo.png"))
        .andExpect(status().isOk());
  }

  @Test
  void clubProfilePictureUpload_withoutGrant_returns403() throws Exception {
    authenticate("USER");
    when(clubAccessService.hasEndpoint(3L, "manage_club_profile_picture")).thenReturn(false);

    mockMvc
        .perform(
            get("/api/storage/upload/clubs/3/profile-picture").param("filename", "logo.png"))
        .andExpect(status().isForbidden());

    verifyNoInteractions(profilePictureService);
  }

  @Test
  void eventAttachmentUpload_returns200() throws Exception {
    when(attachmentService.requestEventAttachmentUpload(1L, 2L, "schedule.pdf"))
        .thenReturn(new S3UploadResponse("https://put", "clubs/1/events/2/schedule.pdf"));

    mockMvc
        .perform(
            get("/api/storage/upload/clubs/1/events/2/attachments")
                .param("filename", "schedule.pdf"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.key").value("clubs/1/events/2/schedule.pdf"));
  }

  @Test
  void postAttachmentUpload_returns200() throws Exception {
    when(attachmentService.requestPostAttachmentUpload(1L, 2L, "flyer.png"))
        .thenReturn(new S3UploadResponse("https://put", "clubs/1/posts/2/flyer.png"));

    mockMvc
        .perform(
            get("/api/storage/upload/clubs/1/posts/2/attachments")
                .param("filename", "flyer.png"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.key").value("clubs/1/posts/2/flyer.png"));
  }

  @Test
  void uploadWithoutFilename_returns400() throws Exception {
    mockMvc
        .perform(get("/api/storage/upload/clubs/3/profile-picture"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(profilePictureService);
  }

  @Test
  void upload_withoutGrant_returns403() throws Exception {
    authenticate("USER");
    when(clubAccessService.hasEndpoint(1L, "manage_event_attachments")).thenReturn(false);

    mockMvc
        .perform(
            get("/api/storage/upload/clubs/1/events/2/attachments")
                .param("filename", "schedule.pdf"))
        .andExpect(status().isForbidden());
  }

  // ── Verify ──────────────────────────────────────────────────────────

  @Test
  void verifyUpload_returns200() throws Exception {
    when(verificationService.verifyAndSave("users/1/pic.png")).thenReturn(true);

    mockMvc
        .perform(post("/api/storage/verify").param("key", "users/1/pic.png"))
        .andExpect(status().isOk());
  }

  @Test
  void verifyUpload_missingObject_returns404() throws Exception {
    when(verificationService.verifyAndSave("users/1/pic.png")).thenReturn(false);

    mockMvc
        .perform(post("/api/storage/verify").param("key", "users/1/pic.png"))
        .andExpect(status().isNotFound());
  }

  @Test
  void verifyUpdate_returns200() throws Exception {
    when(verificationService.verifyAndUpdate("users/1/old.png", "users/1/new.png"))
        .thenReturn(true);

    mockMvc
        .perform(
            post("/api/storage/verify/update")
                .param("oldKey", "users/1/old.png")
                .param("newKey", "users/1/new.png"))
        .andExpect(status().isOk());
  }

  @Test
  void verifyUpdate_missingObject_returns404() throws Exception {
    when(verificationService.verifyAndUpdate("users/1/old.png", "users/1/new.png"))
        .thenReturn(false);

    mockMvc
        .perform(
            post("/api/storage/verify/update")
                .param("oldKey", "users/1/old.png")
                .param("newKey", "users/1/new.png"))
        .andExpect(status().isNotFound());
  }

  // ── Download ────────────────────────────────────────────────────────

  @Test
  void download_returnsPresignedUrl() throws Exception {
    when(storage.presignGetUrl("users/1/pic.png")).thenReturn("https://get");

    mockMvc
        .perform(get("/api/storage/download").param("key", "users/1/pic.png"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value("https://get"));
  }

  @Test
  void download_unknownKey_returns400() throws Exception {
    mockMvc
        .perform(get("/api/storage/download").param("key", "not/a/key"))
        .andExpect(status().isBadRequest());
  }

  // ── Update presigned URLs ───────────────────────────────────────────

  @Test
  void clubProfilePictureUpdate_returns200() throws Exception {
    when(profilePictureService.updateClubProfilePicture(3L, 4L, "logo.png"))
        .thenReturn(new S3UpdateResponse("https://put", "clubs/3/old.png", "clubs/3/new.png"));

    mockMvc
        .perform(
            get("/api/storage/update/clubs/3/profile-picture/4")
                .param("filename", "logo.png"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.oldKey").value("clubs/3/old.png"))
        .andExpect(jsonPath("$.newKey").value("clubs/3/new.png"));
  }

  @Test
  void eventAttachmentUpdate_returns200() throws Exception {
    when(attachmentService.updateEventAttachment(1L, 2L, 5L, "schedule.pdf"))
        .thenReturn(
            new S3UpdateResponse(
                "https://put", "clubs/1/events/2/old.pdf", "clubs/1/events/2/new.pdf"));

    mockMvc
        .perform(
            get("/api/storage/update/clubs/1/events/2/attachments/5")
                .param("filename", "schedule.pdf"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.newKey").value("clubs/1/events/2/new.pdf"));
  }

  @Test
  void postAttachmentUpdate_returns200() throws Exception {
    when(attachmentService.updatePostAttachment(1L, 2L, 5L, "flyer.png"))
        .thenReturn(
            new S3UpdateResponse(
                "https://put", "clubs/1/posts/2/old.png", "clubs/1/posts/2/new.png"));

    mockMvc
        .perform(
            get("/api/storage/update/clubs/1/posts/2/attachments/5")
                .param("filename", "flyer.png"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.oldKey").value("clubs/1/posts/2/old.png"));
  }

  // ── Delete ──────────────────────────────────────────────────────────

  @Test
  void deleteAttachment_returns204() throws Exception {
    mockMvc.perform(delete("/api/storage/attachments/7")).andExpect(status().isNoContent());

    verify(attachmentService).deleteAttachment(7L);
  }

  @Test
  void deleteClubProfilePicture_returns204() throws Exception {
    mockMvc
        .perform(delete("/api/storage/clubs/profile-picture/9"))
        .andExpect(status().isNoContent());

    verify(profilePictureService).deleteClubProfilePicture(9L);
  }
}
