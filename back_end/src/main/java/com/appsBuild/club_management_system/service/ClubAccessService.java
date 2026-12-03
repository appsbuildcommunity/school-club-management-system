package com.appsBuild.club_management_system.service;

import com.appsBuild.club_management_system.exception.impl.NotFoundException;
import com.appsBuild.club_management_system.model.entity.Club;
import com.appsBuild.club_management_system.model.entity.ClubMembership;
import com.appsBuild.club_management_system.model.entity.ClubMembershipProfile;
import com.appsBuild.club_management_system.model.entity.GrantableEndpoint;
import com.appsBuild.club_management_system.model.entity.User;
import com.appsBuild.club_management_system.model.enums.ClubRole;
import com.appsBuild.club_management_system.repository.ClubMembershipEndpointRepository;
import com.appsBuild.club_management_system.repository.ClubMembershipProfileRepository;
import com.appsBuild.club_management_system.repository.ClubMembershipRepository;
import com.appsBuild.club_management_system.repository.ClubRepository;
import com.appsBuild.club_management_system.repository.UserRepository;

import lombok.AllArgsConstructor;

import java.util.List;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

/**
 * Central place for club-scoped authorization checks used by {@code @PreAuthorize} via the
 * {@code clubAccess} SpEL bean.
 */
@Service("clubAccess")
@AllArgsConstructor
public class ClubAccessService {

  private static final String ADMIN_ROLE = "ADMIN";

  private final UserRepository userRepository;
  private final ClubRepository clubRepository;
  private final ClubMembershipRepository clubMembershipRepository;
  private final ClubMembershipEndpointRepository clubMembershipEndpointRepository;
  private final ClubMembershipProfileRepository clubMembershipProfileRepository;

  /** Returns the JWT from the current security context. */
  private Jwt getJwt() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
      throw new IllegalStateException("No JWT in security context");
    }
    return jwt;
  }

  /** Resolves the application user backing the current JWT, or fails with a 404. */
  public User currentUser() {
    Jwt jwt = getJwt();
    Long userId;
    try {
      userId = Long.valueOf(jwt.getSubject());
    } catch (NumberFormatException e) {
      throw new NotFoundException("Invalid user subject: " + jwt.getSubject());
    }
    return userRepository
        .findById(userId)
        .orElseThrow(() -> new NotFoundException("User not found: " + userId));
  }

  /** True if the JWT belongs to the given user id. */
  public boolean isSelf(Long userId) {
    return currentUser().getUserId().equals(userId);
  }

  /** True if the current user has the ADMIN role. */
  public boolean isAdmin() {
    return ADMIN_ROLE.equals(currentUser().getRole());
  }

  /** Roles of the current user. */
  public List<String> roles() {
    return List.of(currentUser().getRole());
  }

  /** Returns the coordination club's id, or fails with a 404 if it has not been created yet. */
  public Long coordinationClubId() {
    return clubRepository
        .findByCoordinationClubTrue()
        .map(Club::getClubId)
        .orElseThrow(() -> new NotFoundException("Coordination club not found"));
  }

  /** True if the caller holds the given endpoint in the club, individually or via a profile. */
  public boolean hasEndpoint(Long clubId, String endpointName) {
    return currentMembership(clubId)
        .map(
            membership -> {
              Long membershipId = membership.getMembershipId();
              return clubMembershipEndpointRepository
                      .existsByClubMembership_MembershipIdAndEndpoint_Name(
                          membershipId, endpointName)
                  || hasProfileEndpoint(membershipId, endpointName);
            })
        .orElse(false);
  }

  /**
   * True if the caller may use the given privileged endpoint. Privileged endpoints live in the
   * coordination club only, so the check is scoped to it: the caller must be its president or hold
   * a grant for the endpoint.
   */
  public boolean hasCoordinationEndpoint(String endpointName) {
    return isCoordinationClubPresident() || hasEndpoint(coordinationClubId(), endpointName);
  }

  /** True if the caller is the president of the coordination club. */
  public boolean isCoordinationClubPresident() {
    return isPresidentOfClub(coordinationClubId());
  }

  /** True if the caller has any membership in the given club (used by view-only endpoints). */
  public boolean hasMembership(Long clubId) {
    return currentMembership(clubId).isPresent();
  }

  /** True if the caller owns the given membership. */
  public boolean isMembershipOwner(Long membershipId) {
    return clubMembershipRepository
        .findById(membershipId)
        .map(m -> m.getUser().getUserId().equals(currentUser().getUserId()))
        .orElse(false);
  }

  private boolean hasProfileEndpoint(Long membershipId, String endpointName) {
    List<ClubMembershipProfile> profiles =
        clubMembershipProfileRepository.findByClubMembership_MembershipId(membershipId);
    for (ClubMembershipProfile cmp : profiles) {
      for (GrantableEndpoint ep : cmp.getClubProfile().getEndpoints()) {
        if (ep.getName().equals(endpointName)) {
          return true;
        }
      }
    }
    return false;
  }

  /** True if the caller is the president of the given club. */
  public boolean isPresidentOfClub(Long clubId) {
    return currentMembership(clubId)
        .map(membership -> membership.getClubRole() == ClubRole.CLUB_PRESIDENT)
        .orElse(false);
  }

  private Optional<ClubMembership> currentMembership(Long clubId) {
    return clubMembershipRepository.findByUser_UserIdAndClub_ClubId(
        currentUser().getUserId(), clubId);
  }

}
