package com.appsBuild.club_management_system.controller;

import com.appsBuild.club_management_system.annotation.Grantable;
import com.appsBuild.club_management_system.dto.club.AssignPrivilegesRequest;
import com.appsBuild.club_management_system.dto.club.ClubProfileRequest;
import com.appsBuild.club_management_system.dto.club.ClubProfileResponse;
import com.appsBuild.club_management_system.dto.privilege.MemberPrivilegesResponse;
import com.appsBuild.club_management_system.model.enums.Category;
import com.appsBuild.club_management_system.service.ClubProfileService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/clubs/{clubId}")
@AllArgsConstructor
public class PrivilegeController {

  private final ClubProfileService clubProfileService;

  // ── Profile CRUD ────────────────────────────────────────────────────

  @PostMapping("/profiles")
  @Grantable(
      name = "manage_profiles",
      description = "Manage role profiles for a club",
      category = Category.MANAGE_MEMBERS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_profiles')")
  public ResponseEntity<ClubProfileResponse> createProfile(
      @PathVariable Long clubId,
      @Valid @RequestBody ClubProfileRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(clubProfileService.createProfile(clubId, request));
  }

  @PutMapping("/profiles/{profileId}")
  @Grantable(
      name = "manage_profiles",
      description = "Manage role profiles for a club",
      category = Category.MANAGE_MEMBERS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_profiles')")
  public ResponseEntity<ClubProfileResponse> updateProfile(
      @PathVariable Long clubId,
      @PathVariable Long profileId,
      @Valid @RequestBody ClubProfileRequest request) {
    return ResponseEntity.ok(clubProfileService.updateProfile(clubId, profileId, request));
  }

  @DeleteMapping("/profiles/{profileId}")
  @Grantable(
      name = "manage_profiles",
      description = "Manage role profiles for a club",
      category = Category.MANAGE_MEMBERS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_profiles')")
  public ResponseEntity<Void> deleteProfile(
      @PathVariable Long clubId,
      @PathVariable Long profileId) {
    clubProfileService.deleteProfile(clubId, profileId);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/profiles")
  @PreAuthorize("hasRole('ADMIN') or @clubAccess.hasMembership(#clubId)")
  public ResponseEntity<List<ClubProfileResponse>> listProfiles(
      @PathVariable Long clubId) {
    return ResponseEntity.ok(clubProfileService.listProfiles(clubId));
  }

  // ── Assignment (two branches) ───────────────────────────────────────

  @PostMapping("/members/{membershipId}/privileges")
  @Grantable(
      name = "assign_profile",
      description = "Assign a profile or individual privileges to a member",
      category = Category.MANAGE_MEMBERS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'assign_profile')")
  public ResponseEntity<Void> assignPrivileges(
      @PathVariable Long clubId,
      @PathVariable Long membershipId,
      @Valid @RequestBody AssignPrivilegesRequest request) {
    clubProfileService.assignPrivileges(clubId, membershipId, request);
    return ResponseEntity.status(HttpStatus.CREATED).build();
  }

  // ── Removal ─────────────────────────────────────────────────────────

  @DeleteMapping("/members/{membershipId}/profiles/{profileId}")
  @Grantable(
      name = "unassign_profile",
      description = "Unassign a profile from a member",
      category = Category.MANAGE_MEMBERS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'unassign_profile')")
  public ResponseEntity<Void> unassignProfile(
      @PathVariable Long clubId,
      @PathVariable Long membershipId,
      @PathVariable Long profileId) {
    clubProfileService.unassignProfile(clubId, membershipId, profileId);
    return ResponseEntity.ok().build();
  }

  @DeleteMapping("/members/{membershipId}/privileges/{endpointName}")
  @Grantable(
      name = "revoke_privilege",
      description = "Revoke an individual privilege from a member",
      category = Category.MANAGE_MEMBERS,
      privileged = false)
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'revoke_privilege')")
  public ResponseEntity<Void> revokePrivilege(
      @PathVariable Long clubId,
      @PathVariable Long membershipId,
      @PathVariable String endpointName) {
    clubProfileService.revokePrivilege(clubId, membershipId, endpointName);
    return ResponseEntity.ok().build();
  }

  // ── View ────────────────────────────────────────────────────────────

  @GetMapping("/members/{membershipId}/privileges")
  @PreAuthorize(
      "hasRole('ADMIN')"
          + " or @clubAccess.isPresidentOfClub(#clubId)"
          + " or @clubAccess.hasEndpoint(#clubId, 'manage_profiles')"
          + " or @clubAccess.hasEndpoint(#clubId, 'assign_profile')"
          + " or @clubAccess.hasEndpoint(#clubId, 'unassign_profile')"
          + " or @clubAccess.hasEndpoint(#clubId, 'revoke_privilege')"
          + " or @clubAccess.isMembershipOwner(#membershipId)")
  public ResponseEntity<MemberPrivilegesResponse> getMemberPrivileges(
      @PathVariable Long clubId,
      @PathVariable Long membershipId) {
    return ResponseEntity.ok(clubProfileService.getMemberPrivileges(clubId, membershipId));
  }
}
