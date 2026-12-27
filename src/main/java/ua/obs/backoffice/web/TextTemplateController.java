package ua.obs.backoffice.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.TextTemplateGateway;
import ua.obs.template.api.v1.*;

/** Texts of messages, documents and applications. The template service refuses to publish a text to its own author. */
@RestController
@RequestMapping("/api/backoffice/v1/text-templates")
public class TextTemplateController {
    private static final String CODE = "[A-Z][A-Z0-9_]{2,63}", LANGUAGE = "uk|en";
    public enum Kind { MESSAGE, DOCUMENT, APPLICATION }
    public enum TextFormat { TEXT, HTML }
    public enum ValueType { TEXT, MULTILINE, NUMBER, AMOUNT, DATE }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VariableBody(@NotBlank @Size(max = 64) String name, @NotBlank @Size(max = 140) String label, @NotNull ValueType type, boolean required, @Size(max = 4000) String defaultValue) { }
    public record ContentBody(@NotNull Kind category, @NotNull TextFormat format, @NotBlank @Size(max = 140) String title, @NotNull @Size(max = 300) String subject,
            @NotBlank @Size(max = 200_000) String body, @NotNull @Size(max = 100) List<@Valid @NotNull VariableBody> variables) { }
    /** Revision 0 creates the template. */
    public record SaveBody(@NotNull @PositiveOrZero Long expectedRevision, @NotNull @Valid ContentBody content) { }
    public record PublishBody(@NotNull @Positive Long expectedRevision) { }
    public record PreviewBody(@NotNull @Size(max = 100) Map<@NotBlank String, @NotNull String> values) { }
    public record View(String code, String language, ContentBody content, long revision, String author, Instant updatedAt, long publishedVersion, boolean unpublishedChanges) { }
    public record PreviewView(TextFormat format, String subject, String body) { }
    private final TextTemplateGateway gateway;
    private final BusinessAudit audit;
    public TextTemplateController(TextTemplateGateway gateway, BusinessAudit audit) { this.gateway = gateway; this.audit = audit; }

    @GetMapping @PreAuthorize("@businessAuthorization.can(authentication, 'templates.read')")
    public ResponseEntity<List<View>> list(@RequestParam(required = false) Kind category) {
        return ok(gateway.list(category == null ? Category.CATEGORY_UNSPECIFIED : Category.valueOf("CATEGORY_" + category)).stream().map(TextTemplateController::view).toList());
    }
    @GetMapping("/{code}/{language}") @PreAuthorize("@businessAuthorization.can(authentication, 'templates.read')")
    public ResponseEntity<View> get(@PathVariable @Pattern(regexp = CODE) String code, @PathVariable @Pattern(regexp = LANGUAGE) String language) { return ok(view(gateway.get(code, language))); }

    @PutMapping("/{code}/{language}") @PreAuthorize("@businessAuthorization.can(authentication, 'templates.manage')")
    public ResponseEntity<View> save(@PathVariable @Pattern(regexp = CODE) String code, @PathVariable @Pattern(regexp = LANGUAGE) String language, @Valid @RequestBody SaveBody request) {
        return ok(view(audit.execute("TEXT_TEMPLATE_SAVE", code + ":" + language, () -> gateway.save(code, language, request.expectedRevision(), content(request.content())))));
    }
    @PostMapping("/{code}/{language}/preview") @PreAuthorize("@businessAuthorization.can(authentication, 'templates.read')")
    public ResponseEntity<PreviewView> preview(@PathVariable @Pattern(regexp = CODE) String code, @PathVariable @Pattern(regexp = LANGUAGE) String language, @Valid @RequestBody PreviewBody request) {
        var result = gateway.preview(code, language, request.values());
        return ok(new PreviewView(TextFormat.valueOf(result.getFormat().name().substring("FORMAT_".length())), result.getSubject(), result.getBody()));
    }
    @PostMapping("/{code}/{language}/publish") @PreAuthorize("@businessAuthorization.can(authentication, 'templates.manage')")
    public ResponseEntity<View> publish(@PathVariable @Pattern(regexp = CODE) String code, @PathVariable @Pattern(regexp = LANGUAGE) String language, @Valid @RequestBody PublishBody request) {
        return ok(view(audit.execute("TEXT_TEMPLATE_PUBLISH", code + ":" + language, () -> gateway.publish(code, language, request.expectedRevision()))));
    }

    private static <T> ResponseEntity<T> ok(T body) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body); }
    private static TemplateContent content(ContentBody value) {
        var result = TemplateContent.newBuilder().setCategory(Category.valueOf("CATEGORY_" + value.category())).setFormat(Format.valueOf("FORMAT_" + value.format())).setTitle(value.title())
                .setSubject(value.subject()).setBody(value.body());
        for (var variable : value.variables()) {
            var item = Variable.newBuilder().setName(variable.name()).setLabel(variable.label()).setType(VariableType.valueOf("VARIABLE_TYPE_" + variable.type())).setRequired(variable.required());
            if (variable.defaultValue() != null) item.setDefaultValue(variable.defaultValue());
            result.addVariables(item);
        }
        return result.build();
    }
    private static View view(Template value) {
        var content = value.getContent();
        return new View(value.getCode(), value.getLanguage(), new ContentBody(Kind.valueOf(content.getCategory().name().substring("CATEGORY_".length())),
                TextFormat.valueOf(content.getFormat().name().substring("FORMAT_".length())), content.getTitle(), content.getSubject(), content.getBody(), content.getVariablesList().stream()
                .map(variable -> new VariableBody(variable.getName(), variable.getLabel(), ValueType.valueOf(variable.getType().name().substring("VARIABLE_TYPE_".length())), variable.getRequired(),
                        variable.hasDefaultValue() ? variable.getDefaultValue() : null)).toList()), value.getRevision(), value.getAuthor(),
                Instant.ofEpochSecond(value.getUpdatedAt().getSeconds(), value.getUpdatedAt().getNanos()), value.getPublishedVersion(), value.getUnpublishedChanges());
    }
}
