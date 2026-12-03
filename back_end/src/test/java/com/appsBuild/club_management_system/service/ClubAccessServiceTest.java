package com.appsBuild.club_management_system.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.appsBuild.club_management_system.model.entity.Club;
import com.appsBuild.club_management_system.model.entity.ClubMembership;
import com.appsBuild.club_management_system.model.entity.ClubMembershipProfile;
import com.appsBuild.club_management_system.model.entity.ClubProfile;
import com.appsBuild.club_management_system.model.entity.GrantableEndpoint;
import com.appsBuild.club_management_system.model.entity.User;
import com.appsBuild.club_management_system.model.enums.ClubRole;
import com.appsBuild.club_management_system.repository.ClubMembershipEndpointRepository;
import com.appsBuild.club_management_system.repository.ClubMembershipProfileRepository;
import com.appsBuild.club_management_system.repository.ClubMembershipRepository;
import com.appsBuild.club_management_system.repository.ClubRepository;
import com.appsBuild.club_management_system.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class ClubAccessServiceTest {

  private static final Long USER_ID = 1L;
  private static final Long CLUB_ID = 10L;
  private static final Long COORDINATION_CLUB_ID = 20L;
  private static final Long MEMBERSHIP_ID = 100L;
  private static final String ENDPOINT = "manage_posts";

  @Mock private UserRepository userRepository;
  @Mock private ClubRepository clubRepository;
  @Mock private ClubMembershipRepository clubMembershipRepository;
  @Mock private ClubMembershipEndpointRepository clubMembershipEndpointRepository;
  @Mock private ClubMembershipProfileRepository clubMembershipProfileRepository;
  @InjectMocks private ClubAccessService clubAccessService;

  @BeforeEach
  void setUp() {
    Jwt jwt = Jwt.withTokenValue("token")
        .header("alg", "none")
        .claim("sub", USER_ID.toString())
        .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    when(userRepository.findById(USER_ID))
        .thenReturn(Optional.of(User.builder().userId(USER_ID).build()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void hasEndpoint_withIndividualGrant_returnsTrue() {
    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(USER_ID, CLUB_ID))
        .thenReturn(Optional.of(membership(ClubRole.ASSISTANT_MEMBER)));
    when(clubMembershipEndpointRepository
            .existsByClubMembership_MembershipIdAndEndpoint_Name(MEMBERSHIP_ID, ENDPOINT))
        .thenReturn(true);

    assertTrue(clubAccessService.hasEndpoint(CLUB_ID, ENDPOINT));
    verify(clubMembershipProfileRepository, never())
        .findByClubMembership_MembershipId(any());
  }

  @Test
  void hasEndpoint_withProfileGrant_returnsTrue() {
    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(USER_ID, CLUB_ID))
        .thenReturn(Optional.of(membership(ClubRole.ASSISTANT_MEMBER)));
    when(clubMembershipEndpointRepository
            .existsByClubMembership_MembershipIdAndEndpoint_Name(MEMBERSHIP_ID, ENDPOINT))
        .thenReturn(false);
    when(clubMembershipProfileRepository.findByClubMembership_MembershipId(MEMBERSHIP_ID))
        .thenReturn(List.of(profileGranting(ENDPOINT)));

    assertTrue(clubAccessService.hasEndpoint(CLUB_ID, ENDPOINT));
  }

  @Test
  void hasEndpoint_withoutGrant_returnsFalse_evenForPresident() {
    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(USER_ID, CLUB_ID))
        .thenReturn(Optional.of(membership(ClubRole.CLUB_PRESIDENT)));
    when(clubMembershipEndpointRepository
            .existsByClubMembership_MembershipIdAndEndpoint_Name(MEMBERSHIP_ID, ENDPOINT))
        .thenReturn(false);
    when(clubMembershipProfileRepository.findByClubMembership_MembershipId(MEMBERSHIP_ID))
        .thenReturn(List.of());

    assertFalse(clubAccessService.hasEndpoint(CLUB_ID, ENDPOINT));
  }

  @Test
  void hasEndpoint_withoutMembership_returnsFalse() {
    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(USER_ID, CLUB_ID))
        .thenReturn(Optional.empty());

    assertFalse(clubAccessService.hasEndpoint(CLUB_ID, ENDPOINT));
    verifyNoInteractions(clubMembershipEndpointRepository, clubMembershipProfileRepository);
  }

  @Test
  void isPresidentOfClub_checksOnlyTheClubRole() {
    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(USER_ID, CLUB_ID))
        .thenReturn(Optional.of(membership(ClubRole.CLUB_PRESIDENT)));
    assertTrue(clubAccessService.isPresidentOfClub(CLUB_ID));

    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(USER_ID, CLUB_ID))
        .thenReturn(Optional.of(membership(ClubRole.ASSISTANT_MEMBER)));
    assertFalse(clubAccessService.isPresidentOfClub(CLUB_ID));
  }

  @Test
  void hasCoordinationEndpoint_withCoordinationPresident_returnsTrue() {
    when(clubRepository.findByCoordinationClubTrue())
        .thenReturn(Optional.of(Club.builder().clubId(COORDINATION_CLUB_ID).build()));
    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(
            USER_ID, COORDINATION_CLUB_ID))
        .thenReturn(Optional.of(membership(ClubRole.CLUB_PRESIDENT)));

    assertTrue(clubAccessService.hasCoordinationEndpoint("create_club"));
    verifyNoInteractions(clubMembershipEndpointRepository, clubMembershipProfileRepository);
  }

  @Test
  void hasCoordinationEndpoint_withGrantInCoordinationClub_returnsTrue() {
    when(clubRepository.findByCoordinationClubTrue())
        .thenReturn(Optional.of(Club.builder().clubId(COORDINATION_CLUB_ID).build()));
    when(clubMembershipRepository.findByUser_UserIdAndClub_ClubId(
            USER_ID, COORDINATION_CLUB_ID))
        .thenReturn(Optional.of(membership(ClubRole.ASSISTANT_MEMBER)));
    when(clubMembershipEndpointRepository
            .existsByClubMembership_MembershipIdAndEndpoint_Name(MEMBERSHIP_ID, "create_club"))
        .thenReturn(true);

    assertTrue(clubAccessService.hasCoordinationEndpoint("create_club"));
  }

  private ClubMembership membership(ClubRole role) {
    return ClubMembership.builder().membershipId(MEMBERSHIP_ID).clubRole(role).build();
  }

  private ClubMembershipProfile profileGranting(String endpointName) {
    return ClubMembershipProfile.builder()
        .clubProfile(
            ClubProfile.builder()
                .endpoints(List.of(GrantableEndpoint.builder().name(endpointName).build()))
                .build())
        .build();
  }
}
