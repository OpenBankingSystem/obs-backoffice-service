package ua.obs.backoffice.infrastructure.grpc.gateway;

import com.google.protobuf.ByteString;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.ticket.api.v1.*;
import ua.obs.ticket.api.v1.TicketBackofficeServiceGrpc.TicketBackofficeServiceBlockingStub;

@Component
public class TicketGateway {
    private final BusinessGrpcClients clients;
    public TicketGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public ListTicketsResponse list(TicketQueue queue, TicketState state, String query, UUID clientId, int page, int size) {
        var request = ListTicketsRequest.newBuilder().setEmployee(employee()).setQueue(queue).setPage(page).setSize(size);
        if (state != null) request.setState(state);
        if (query != null && !query.isBlank()) request.setQuery(query);
        if (clientId != null) request.setClientId(clientId.toString());
        return call(stub -> stub.listTickets(request.build()));
    }
    public TicketThread thread(UUID id, int page, int size) {
        var request = ReadThreadRequest.newBuilder().setEmployee(employee()).setTicketId(id.toString()).setPage(page).setSize(size).build();
        return call(stub -> stub.readThread(request));
    }
    public Ticket claim(UUID id, boolean takeOver) {
        var request = ClaimTicketRequest.newBuilder().setEmployee(employee()).setTicketId(id.toString()).setTakeOver(takeOver).build();
        return call(stub -> stub.claimTicket(request));
    }
    public TicketMessage write(UUID id, String content, boolean internalNote, String idempotencyKey) {
        var request = AddMessageRequest.newBuilder().setEmployee(employee()).setTicketId(id.toString()).setContent(content)
                .setInternalNote(internalNote).setIdempotencyKey(idempotencyKey).build();
        return call(stub -> stub.addMessage(request));
    }
    public Ticket finish(UUID id, boolean rejected, String comment) {
        var request = FinishTicketRequest.newBuilder().setEmployee(employee()).setTicketId(id.toString()).setRejected(rejected).setComment(comment).build();
        return call(stub -> stub.finishTicket(request));
    }
    public TicketAttachment upload(UUID id, UUID messageId, String fileName, byte[] content, String idempotencyKey) {
        var request = UploadAttachmentRequest.newBuilder().setEmployee(employee()).setTicketId(id.toString()).setMessageId(messageId.toString())
                .setFileName(fileName).setContent(ByteString.copyFrom(content)).setIdempotencyKey(idempotencyKey).build();
        return call(stub -> stub.uploadAttachment(request));
    }
    public AttachmentFile download(UUID id, UUID attachmentId) {
        var request = DownloadAttachmentRequest.newBuilder().setEmployee(employee()).setTicketId(id.toString()).setAttachmentId(attachmentId.toString()).build();
        return call(stub -> stub.downloadAttachment(request));
    }
    private <T> T call(Function<TicketBackofficeServiceBlockingStub, T> operation) {
        return clients.invoke("ticket", channel -> operation.apply(TicketBackofficeServiceGrpc.newBlockingStub(channel)));
    }
    /** The ticket service shows colleagues who answers a customer. */
    private static Employee employee() {
        var actor = BusinessRequestContext.principal();
        return Employee.newBuilder().setEmployeeId(actor.employeeId().toString()).setName(actor.displayName()).setEmail(actor.email()).build();
    }
}
