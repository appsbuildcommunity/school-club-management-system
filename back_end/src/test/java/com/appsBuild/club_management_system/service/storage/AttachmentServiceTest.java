package com.appsBuild.club_management_system.service.storage;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.appsBuild.club_management_system.exception.ApplicationException;
import com.appsBuild.club_management_system.exception.impl.NotFoundException;
import com.appsBuild.club_management_system.model.entity.Attachment;
import com.appsBuild.club_management_system.model.entity.Club;
import com.appsBuild.club_management_system.model.entity.Event;
import com.appsBuild.club_management_system.model.enums.AttachmentType;
import com.appsBuild.club_management_system.repository.AttachmentRepository;
import com.appsBuild.club_management_system.repository.EventRepository;
import com.appsBuild.club_management_system.repository.PostRepository;
import com.appsBuild.club_management_system.service.ClubAccessService;
import java.util.ArrayList;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class AttachmentServiceTest {

  @Mock private S3ObjectStorageService storage;
  @Mock private AttachmentRepository attachmentRepository;
  @Mock private EventRepository eventRepository;
  @Mock private PostRepository postRepository;
  @Mock private ClubAccessService clubAccessService;

  @InjectMocks private AttachmentService attachmentService;

  @Test
  void requestEventAttachmentUpload_eventNotInClub_throwsNotFound() {
    when(eventRepository.existsByEventIdAndClub_ClubId(2L, 1L)).thenReturn(false);

    assertThrows(
        NotFoundException.class,
        () -> attachmentService.requestEventAttachmentUpload(1L, 2L, "schedule.pdf"));

    verifyNoInteractions(storage);
  }

  @Test
  void requestPostAttachmentUpload_postNotInClub_throwsNotFound() {
    when(postRepository.existsByPostIdAndClub_ClubId(2L, 1L)).thenReturn(false);

    assertThrows(
        NotFoundException.class,
        () -> attachmentService.requestPostAttachmentUpload(1L, 2L, "flyer.png"));

    verifyNoInteractions(storage);
  }

  @Test
  void requestEventAttachmentUpload_unsupportedType_throwsApplicationException() {
    when(eventRepository.existsByEventIdAndClub_ClubId(2L, 1L)).thenReturn(true);
    when(storage.resolveExtension("notes.txt")).thenReturn("txt");
    when(storage.resolveContentType("notes.txt")).thenReturn("text/plain");

    assertThrows(
        ApplicationException.class,
        () -> attachmentService.requestEventAttachmentUpload(1L, 2L, "notes.txt"));

    verify(storage, never()).presignPutUrl(anyString(), anyString());
  }

  @Test
  void handleUpload_eventAttachment_setsTypeAndPersists() {
    Event event =
        Event.builder()
            .eventId(2L)
            .club(Club.builder().clubId(1L).build())
            .attachments(new ArrayList<>())
            .build();
    when(eventRepository.findById(2L)).thenReturn(Optional.of(event));
    when(storage.resolveContentType("clubs/1/events/2/a.png")).thenReturn("image/png");

    attachmentService.handleUpload("clubs/1/events/2/a.png");

    assertEquals(1, event.getAttachments().size());
    assertEquals(AttachmentType.IMAGE, event.getAttachments().get(0).getType());
    verify(eventRepository).save(event);
  }

  @Test
  void updateEventAttachment_wrongEvent_throwsAccessDenied() {
    when(eventRepository.existsByEventIdAndClub_ClubId(2L, 1L)).thenReturn(true);
    Attachment attachment =
        Attachment.builder()
            .attachmentId(5L)
            .s3Key("clubs/1/events/3/a.png")
            .type(AttachmentType.IMAGE)
            .build();
    when(attachmentRepository.findById(5L)).thenReturn(Optional.of(attachment));

    assertThrows(
        AccessDeniedException.class,
        () -> attachmentService.updateEventAttachment(1L, 2L, 5L, "new.png"));
  }

  @Test
  void deleteAttachment_withoutPrivilege_throwsAccessDenied() {
    Attachment attachment =
        Attachment.builder()
            .attachmentId(5L)
            .s3Key("clubs/1/events/2/a.png")
            .type(AttachmentType.IMAGE)
            .build();
    when(attachmentRepository.findById(5L)).thenReturn(Optional.of(attachment));
    when(clubAccessService.isAdmin()).thenReturn(false);
    when(clubAccessService.hasEndpoint(1L, "manage_event_attachments")).thenReturn(false);

    assertThrows(
        AccessDeniedException.class, () -> attachmentService.deleteAttachment(5L));

    verifyNoInteractions(storage);
  }

  @Test
  void deleteAttachment_deletesObjectAndRow() {
    Attachment attachment =
        Attachment.builder()
            .attachmentId(5L)
            .s3Key("clubs/1/posts/2/a.png")
            .type(AttachmentType.IMAGE)
            .build();
    when(attachmentRepository.findById(5L)).thenReturn(Optional.of(attachment));
    when(clubAccessService.isAdmin()).thenReturn(true);

    attachmentService.deleteAttachment(5L);

    verify(storage).deleteObject("clubs/1/posts/2/a.png");
    verify(attachmentRepository).delete(attachment);
  }
}
