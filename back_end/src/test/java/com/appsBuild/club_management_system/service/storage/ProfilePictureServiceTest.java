package com.appsBuild.club_management_system.service.storage;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.appsBuild.club_management_system.exception.ApplicationException;
import com.appsBuild.club_management_system.exception.impl.NotFoundException;
import com.appsBuild.club_management_system.model.entity.Club;
import com.appsBuild.club_management_system.model.entity.ProfilePicture;
import com.appsBuild.club_management_system.model.entity.User;
import com.appsBuild.club_management_system.repository.ClubRepository;
import com.appsBuild.club_management_system.repository.ProfilePictureRepository;
import com.appsBuild.club_management_system.repository.UserRepository;
import com.appsBuild.club_management_system.service.ClubAccessService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class ProfilePictureServiceTest {

  @Mock private S3ObjectStorageService storage;
  @Mock private ProfilePictureRepository profilePictureRepository;
  @Mock private UserRepository userRepository;
  @Mock private ClubRepository clubRepository;
  @Mock private ClubAccessService clubAccessService;

  @InjectMocks private ProfilePictureService profilePictureService;

  @Test
  void requestUserProfilePictureUpload_missingUser_throwsNotFound() {
    when(userRepository.findById(99L)).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class,
        () -> profilePictureService.requestUserProfilePictureUpload(99L, "pic.png"));

    verifyNoInteractions(storage);
  }

  @Test
  void requestClubProfilePictureUpload_missingClub_throwsNotFound() {
    when(clubRepository.findById(99L)).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class,
        () -> profilePictureService.requestClubProfilePictureUpload(99L, "logo.png"));

    verifyNoInteractions(storage);
  }

  @Test
  void updateUserProfilePicture_foreignPicture_throwsAccessDenied() {
    User user = User.builder().userId(1L).username("alice").build();
    ProfilePicture picture =
        ProfilePicture.builder().profilePictureId(7L).s3Key("users/2/pic.png").build();
    when(userRepository.findById(1L)).thenReturn(Optional.of(user));
    when(profilePictureRepository.findById(7L)).thenReturn(Optional.of(picture));

    assertThrows(
        AccessDeniedException.class,
        () -> profilePictureService.updateUserProfilePicture(1L, 7L, "new.png"));
  }

  @Test
  void deleteCurrentUserProfilePicture_clearsReferenceAndDeletesObject() {
    ProfilePicture picture =
        ProfilePicture.builder().profilePictureId(7L).s3Key("users/1/pic.png").build();
    User user =
        User.builder().userId(1L).username("alice").profilePicture(picture).build();
    when(clubAccessService.currentUser()).thenReturn(user);

    profilePictureService.deleteCurrentUserProfilePicture();

    assertNull(user.getProfilePicture());
    verify(userRepository).save(user);
    verify(storage).deleteObject("users/1/pic.png");
    verify(profilePictureRepository).delete(picture);
  }

  @Test
  void deleteCurrentUserProfilePicture_withoutPicture_doesNothing() {
    User user = User.builder().userId(1L).username("alice").build();
    when(clubAccessService.currentUser()).thenReturn(user);

    profilePictureService.deleteCurrentUserProfilePicture();

    verifyNoInteractions(storage, profilePictureRepository);
    verify(userRepository, never()).save(any());
  }

  @Test
  void deleteClubProfilePicture_withoutPrivilege_throwsAccessDenied() {
    ProfilePicture picture =
        ProfilePicture.builder().profilePictureId(7L).s3Key("clubs/1/logo.png").build();
    when(profilePictureRepository.findById(7L)).thenReturn(Optional.of(picture));
    when(clubAccessService.isAdmin()).thenReturn(false);
    when(clubAccessService.hasEndpoint(1L, "manage_club_profile_picture")).thenReturn(false);

    assertThrows(
        AccessDeniedException.class, () -> profilePictureService.deleteClubProfilePicture(7L));

    verifyNoInteractions(storage);
  }

  @Test
  void deleteClubProfilePicture_withGrant_deletesObject() {
    ProfilePicture picture =
        ProfilePicture.builder().profilePictureId(7L).s3Key("clubs/1/logo.png").build();
    Club club = Club.builder().clubId(1L).profilePicture(picture).build();
    when(profilePictureRepository.findById(7L)).thenReturn(Optional.of(picture));
    when(clubAccessService.isAdmin()).thenReturn(false);
    when(clubAccessService.hasEndpoint(1L, "manage_club_profile_picture")).thenReturn(true);
    when(clubRepository.findById(1L)).thenReturn(Optional.of(club));

    profilePictureService.deleteClubProfilePicture(7L);

    assertNull(club.getProfilePicture());
    verify(clubRepository).save(club);
    verify(storage).deleteObject("clubs/1/logo.png");
    verify(profilePictureRepository).delete(picture);
  }

  @Test
  void deleteClubProfilePicture_clearsReferenceAndDeletesObject() {
    ProfilePicture picture =
        ProfilePicture.builder().profilePictureId(7L).s3Key("clubs/1/logo.png").build();
    Club club = Club.builder().clubId(1L).profilePicture(picture).build();
    when(profilePictureRepository.findById(7L)).thenReturn(Optional.of(picture));
    when(clubAccessService.isAdmin()).thenReturn(true);
    when(clubRepository.findById(1L)).thenReturn(Optional.of(club));

    profilePictureService.deleteClubProfilePicture(7L);

    assertNull(club.getProfilePicture());
    verify(clubRepository).save(club);
    verify(storage).deleteObject("clubs/1/logo.png");
    verify(profilePictureRepository).delete(picture);
  }

  @Test
  void updateClubProfilePicture_foreignPicture_throwsAccessDenied() {
    Club club = Club.builder().clubId(1L).build();
    ProfilePicture picture =
        ProfilePicture.builder().profilePictureId(7L).s3Key("clubs/2/logo.png").build();
    when(clubRepository.findById(1L)).thenReturn(Optional.of(club));
    when(profilePictureRepository.findById(7L)).thenReturn(Optional.of(picture));

    assertThrows(
        AccessDeniedException.class,
        () -> profilePictureService.updateClubProfilePicture(1L, 7L, "new.png"));
  }

  @Test
  void handleUpload_unknownKey_throwsApplicationException() {
    assertThrows(
        ApplicationException.class, () -> profilePictureService.handleUpload("unknown/key"));
  }
}
