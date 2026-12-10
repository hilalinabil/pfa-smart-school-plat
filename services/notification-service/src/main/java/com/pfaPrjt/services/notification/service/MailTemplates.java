package com.pfaPrjt.services.notification.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import com.pfaPrjt.services.notification.config.NotificationProperties;

/**
 * Email templates: {@code src/main/resources/mail/<template>.subject|.txt|.html}, with
 * {@code {{parameter}}} placeholders. Values are HTML-escaped in the HTML part. Parameters whose
 * name ends with {@code At} and hold an ISO instant are written as a French date in
 * {@code MAIL_TIME_ZONE}. A template name is a plain identifier, so no path can be injected.
 */
@Component
public class MailTemplates {

    public record RenderedMail(String subject, String text, String html) {
    }

    /** The command can never be processed: no retry, straight to the dead-letter topic. */
    public static class TemplateException extends IllegalArgumentException {
        public TemplateException(String message) {
            super(message);
        }
    }

    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{0,63}$");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([A-Za-z0-9_]+)}}");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy 'à' HH'h'mm", Locale.FRENCH);

    private final NotificationProperties properties;
    private final Map<String, String> cache = new HashMap<>();

    public MailTemplates(NotificationProperties properties) {
        this.properties = properties;
    }

    public RenderedMail render(String template, Map<String, String> parameters) {
        if (template == null || !NAME.matcher(template).matches()) {
            throw new TemplateException("Invalid template name");
        }
        Map<String, String> values = new HashMap<>();
        parameters.forEach((k, v) -> values.put(k, displayValue(k, v)));
        return new RenderedMail(
                fill(load(template, "subject"), values, false).strip(),
                fill(load(template, "txt"), values, false),
                fill(load(template, "html"), values, true));
    }

    private String displayValue(String name, String value) {
        if (value != null && name.endsWith("At")) {
            try {
                return DATE.format(Instant.parse(value).atZone(properties.mail().timeZone()));
            } catch (DateTimeParseException notADate) {
                return value;
            }
        }
        return value;
    }

    private static String fill(String source, Map<String, String> values, boolean html) {
        Matcher m = PLACEHOLDER.matcher(source);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = values.get(m.group(1));
            if (value == null) {
                throw new TemplateException("Missing template parameter " + m.group(1));
            }
            m.appendReplacement(out, Matcher.quoteReplacement(html ? HtmlUtils.htmlEscape(value, "UTF-8") : value));
        }
        m.appendTail(out);
        return out.toString();
    }

    private synchronized String load(String template, String part) {
        return cache.computeIfAbsent(template + "." + part, file -> {
            ClassPathResource resource = new ClassPathResource("mail/" + file);
            if (!resource.exists()) {
                throw new TemplateException("Unknown template " + template);
            }
            try (InputStream in = resource.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read mail template " + file, e);
            }
        });
    }
}
