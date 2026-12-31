package ua.obs.backoffice.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.google.protobuf.Timestamp;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.gateway.TicketGateway;
import ua.obs.ticket.api.v1.*;

/** Correspondence with customers. The audit names the ticket, never the text or the file. */
@RestController
@RequestMapping("/api/backoffice/v1/tickets")
public class TicketController {
    private static final String READ = "@businessAuthorization.can(authentication, 'tickets.read')";
    private static final String MANAGE = "@businessAuthorization.can(authentication, 'tickets.manage')";
    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    public enum Queue { ALL, UNASSIGNED, MINE }
    public enum State { NEW, ASSIGNED, IN_PROGRESS, RESOLVED, CLOSED, REJECTED }
    public enum Outcome { RESOLVED, REJECTED }
    public record Claim(boolean takeOver) { }
    public record NewMessage(@NotBlank @Size(max = 5000) String content, boolean internalNote) { }
    public record Finish(@NotNull Outcome outcome, @NotBlank @Size(max = 5000) String comment) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TicketView(String id, String clientId, String userId, State state, String type, String priority, String topicName, String title,
            String groupName, String assignedEmployeeId, String assignedEmployeeName, Instant createdAt, Instant updatedAt, boolean awaitingReply,
            Integer satisfactionRating, String customerFeedback, long version) { }
    public record TicketPage(List<TicketView> tickets, long total) { }
    public enum FileStatus { AVAILABLE, CHECKING, BLOCKED }
    public record AttachmentView(String id, String fileName, long sizeBytes, FileStatus status) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MessageView(String id, boolean fromCustomer, String authorId, String authorName, String content, boolean internalNote,
            Instant createdAt, List<AttachmentView> attachments) { }
    public record ThreadView(TicketView ticket, List<MessageView> messages, long totalMessages) { }

    private final TicketGateway gateway;
    private final BusinessAudit audit;
    public TicketController(TicketGateway gateway, BusinessAudit audit) { this.gateway = gateway; this.audit = audit; }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<TicketPage> list(@RequestParam(defaultValue = "ALL") Queue queue, @RequestParam(required = false) State state,
            @RequestParam(required = false) @Size(max = 255) String query, @RequestParam(required = false) UUID clientId,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        var found = audit.execute("TICKETS_LIST", "tickets queue:" + queue, () -> gateway.list(TicketQueue.valueOf("TICKET_QUEUE_" + queue),
                state == null ? null : TicketState.valueOf("TICKET_STATE_" + state), query, clientId, page, size));
        return ok(new TicketPage(found.getTicketsList().stream().map(TicketController::view).toList(), found.getTotal()));
    }
    @GetMapping("/{id}") @PreAuthorize(READ)
    public ResponseEntity<ThreadView> thread(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "100") @Min(1) @Max(100) int size) {
        var thread = audit.execute("TICKET_READ", "ticket:" + id, () -> gateway.thread(id, page, size));
        return ok(new ThreadView(view(thread.getTicket()), thread.getMessagesList().stream().map(TicketController::view).toList(), thread.getTotalMessages()));
    }
    /** Taking a ticket from a colleague is an administrator's decision. */
    @PostMapping("/{id}/claim") @PreAuthorize(MANAGE + " and (!#p1.takeOver() or @businessAuthorization.can(authentication, 'tickets.reassign'))")
    public ResponseEntity<TicketView> claim(@PathVariable UUID id, @RequestBody Claim request) {
        return ok(view(audit.execute(request.takeOver() ? "TICKET_TAKE_OVER" : "TICKET_CLAIM", "ticket:" + id, () -> gateway.claim(id, request.takeOver()))));
    }
    @PostMapping("/{id}/messages") @PreAuthorize(MANAGE)
    public ResponseEntity<MessageView> write(@PathVariable UUID id, @Valid @RequestBody NewMessage request, @RequestHeader("Idempotency-Key") String key) {
        String scoped = BusinessRequestContext.idempotencyKey(key);
        return ok(view(audit.execute(request.internalNote() ? "TICKET_NOTE" : "TICKET_REPLY", "ticket:" + id,
                () -> gateway.write(id, request.content(), request.internalNote(), scoped))));
    }
    @PostMapping("/{id}/finish") @PreAuthorize(MANAGE)
    public ResponseEntity<TicketView> finish(@PathVariable UUID id, @Valid @RequestBody Finish request) {
        return ok(view(audit.execute("TICKET_FINISH", "ticket:" + id + " outcome:" + request.outcome(),
                () -> gateway.finish(id, request.outcome() == Outcome.REJECTED, request.comment()))));
    }
    @PostMapping(value = "/{id}/messages/{messageId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public ResponseEntity<AttachmentView> upload(@PathVariable UUID id, @PathVariable UUID messageId, @RequestPart("file") MultipartFile file,
            @RequestHeader("Idempotency-Key") String key) throws IOException {
        String scoped = BusinessRequestContext.idempotencyKey(key);
        if (file.isEmpty()) throw new BackofficeProblem(400, "INVALID_REQUEST");
        if (file.getSize() > MAX_FILE_BYTES) throw new BackofficeProblem(413, "ATTACHMENT_TOO_LARGE");
        String name = file.getOriginalFilename() == null ? "attachment" : file.getOriginalFilename();
        byte[] content = file.getBytes();
        return ok(view(audit.execute("TICKET_ATTACHMENT_UPLOAD", "ticket:" + id + " message:" + messageId, () -> gateway.upload(id, messageId, name, content, scoped))));
    }
    @GetMapping("/{id}/attachments/{attachmentId}") @PreAuthorize(READ)
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID attachmentId) {
        var file = audit.execute("TICKET_ATTACHMENT_READ", "ticket:" + id + " attachment:" + attachmentId, () -> gateway.download(id, attachmentId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.getFileName(), StandardCharsets.UTF_8).build().toString())
                .body(file.getContent().toByteArray());
    }

    private static <T> ResponseEntity<T> ok(T body) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body); }
    private static TicketView view(Ticket t) {
        return new TicketView(t.getTicketId(), t.hasClientId() ? t.getClientId() : null, t.getUserId(), State.valueOf(t.getState().name().substring("TICKET_STATE_".length())),
                t.getType(), t.getPriority(), t.getTopicName(), t.getTitle(), t.getGroupName(), t.hasAssignedEmployeeId() ? t.getAssignedEmployeeId() : null,
                t.hasAssignedEmployeeName() ? t.getAssignedEmployeeName() : null, time(t.getCreatedAt()), time(t.getUpdatedAt()), t.getAwaitingReply(),
                t.hasSatisfactionRating() ? t.getSatisfactionRating() : null, t.hasCustomerFeedback() ? t.getCustomerFeedback() : null, t.getVersion());
    }
    private static MessageView view(TicketMessage m) {
        return new MessageView(m.getMessageId(), m.getFromCustomer(), m.getAuthorId(), m.hasAuthorName() ? m.getAuthorName() : null, m.getContent(),
                m.getInternalNote(), time(m.getCreatedAt()), m.getAttachmentsList().stream().map(TicketController::view).toList());
    }
    private static AttachmentView view(TicketAttachment a) { return new AttachmentView(a.getAttachmentId(), a.getFileName(), a.getSizeBytes(), switch (a.getStatus()) {
        case ATTACHMENT_STATUS_UNSPECIFIED, ATTACHMENT_STATUS_AVAILABLE -> FileStatus.AVAILABLE;
        case ATTACHMENT_STATUS_BLOCKED -> FileStatus.BLOCKED;
        // An unknown state is not a permission to open the file.
        case ATTACHMENT_STATUS_CHECKING, UNRECOGNIZED -> FileStatus.CHECKING;
    }); }
    private static Instant time(Timestamp value) { return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()); }
}
