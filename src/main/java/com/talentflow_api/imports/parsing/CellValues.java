package com.talentflow_api.imports.parsing;

import com.talentflow_api.imports.service.ImportDiagnosticCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/**
 * Strict value conversions for the literal formats found in the hackathon sources. Every failure raises an
 * {@link InvalidRowException} naming the column so the row is rejected with a diagnostic instead of guessed.
 */
public final class CellValues {

    /** Scale used for hours and percentages; matches numeric(…,4) columns so re-imports compare equal. */
    public static final int DECIMAL_SCALE = 4;

    public static final ZoneId LINKEDIN_ZONE = ZoneId.of("America/Los_Angeles");

    private static final List<DateTimeFormatter> DATE_TIME_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));

    private static final List<DateTimeFormatter> DATE_FORMATS =
            List.of(DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("dd/MM/yyyy"));

    private static final DateTimeFormatter LINKEDIN_TIMESTAMP =
            DateTimeFormatter.ofPattern("M/d/yy, h:mm a", Locale.US);

    private CellValues() {}

    public static LocalDate date(SourceRecord record, String column) {
        String value = record.get(column);
        if (value == null) {
            return null;
        }
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(value, format);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        LocalDateTime dateTime = tryDateTime(value);
        if (dateTime != null) {
            return dateTime.toLocalDate();
        }
        throw invalid(column, value, "a date");
    }

    /** Local date-time interpreted as UTC (IFCAM timestamps carry no zone). */
    public static Instant utcInstant(SourceRecord record, String column) {
        String value = record.get(column);
        if (value == null) {
            return null;
        }
        LocalDateTime dateTime = tryDateTime(value);
        if (dateTime == null) {
            LocalDate date = date(record, column);
            if (date == null) {
                return null;
            }
            return date.atStartOfDay().toInstant(ZoneOffset.UTC);
        }
        return dateTime.toInstant(ZoneOffset.UTC);
    }

    /** LinkedIn "10/23/26, 8:18 AM" timestamps labelled PST/PDT. */
    public static Instant linkedInInstant(SourceRecord record, String column) {
        String value = record.get(column);
        if (value == null) {
            return null;
        }
        String normalized = value.replace('\u202f', ' ').replace('\u00a0', ' ').toUpperCase(Locale.ROOT);
        try {
            return LocalDateTime.parse(normalized, LINKEDIN_TIMESTAMP)
                    .atZone(LINKEDIN_ZONE)
                    .toInstant();
        } catch (DateTimeParseException exception) {
            throw invalid(column, value, "a M/d/yy, h:mm a timestamp");
        }
    }

    public static BigDecimal decimal(SourceRecord record, String column) {
        String value = record.get(column);
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.replace(',', '.'));
        } catch (NumberFormatException exception) {
            throw invalid(column, value, "a number");
        }
    }

    public static BigDecimal scaled(BigDecimal value) {
        return value == null ? null : value.setScale(DECIMAL_SCALE, RoundingMode.HALF_UP);
    }

    public static Integer integer(SourceRecord record, String column) {
        BigDecimal value = decimal(record, column);
        if (value == null) {
            return null;
        }
        try {
            return value.intValueExact();
        } catch (ArithmeticException exception) {
            throw invalid(column, record.get(column), "an integer");
        }
    }

    public static Boolean bool(SourceRecord record, String column) {
        String value = record.get(column);
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "1", "y" -> Boolean.TRUE;
            case "false", "no", "0", "n" -> Boolean.FALSE;
            default -> throw invalid(column, value, "a boolean");
        };
    }

    /** Minutes to hours at {@link #DECIMAL_SCALE}. */
    public static BigDecimal minutesAsHours(SourceRecord record, String column) {
        BigDecimal minutes = decimal(record, column);
        return minutes == null ? null : minutes.divide(BigDecimal.valueOf(60), DECIMAL_SCALE, RoundingMode.HALF_UP);
    }

    /** "HH:mm:ss" (LinkedIn viewed time) to hours at {@link #DECIMAL_SCALE}. */
    public static BigDecimal durationAsHours(SourceRecord record, String column) {
        String value = record.get(column);
        if (value == null) {
            return null;
        }
        String[] parts = value.split(":");
        if (parts.length != 3) {
            throw invalid(column, value, "a HH:mm:ss duration");
        }
        try {
            long seconds = Long.parseLong(parts[0]) * 3600 + Long.parseLong(parts[1]) * 60 + Long.parseLong(parts[2]);
            return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(3600), DECIMAL_SCALE, RoundingMode.HALF_UP);
        } catch (NumberFormatException exception) {
            throw invalid(column, value, "a HH:mm:ss duration");
        }
    }

    /** "100%" or "100" to a 0–100 percentage; outside the range is rejected with OUT_OF_RANGE. */
    public static BigDecimal percent(SourceRecord record, String column) {
        String value = record.get(column);
        if (value == null) {
            return null;
        }
        String stripped =
                value.endsWith("%") ? value.substring(0, value.length() - 1).strip() : value;
        BigDecimal number;
        try {
            number = new BigDecimal(stripped.replace(',', '.'));
        } catch (NumberFormatException exception) {
            throw invalid(column, value, "a percentage");
        }
        return requirePercentRange(column, value, number);
    }

    public static BigDecimal requirePercentRange(String column, String raw, BigDecimal percent) {
        if (percent.signum() < 0 || percent.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new InvalidRowException(
                    ImportDiagnosticCode.OUT_OF_RANGE,
                    "Column '" + column + "' value '" + raw + "' is outside the accepted range");
        }
        return scaled(percent);
    }

    private static LocalDateTime tryDateTime(String value) {
        for (DateTimeFormatter format : DATE_TIME_FORMATS) {
            try {
                return LocalDateTime.parse(value, format);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        return null;
    }

    private static InvalidRowException invalid(String column, String value, String expected) {
        return new InvalidRowException("Column '" + column + "' value '" + value + "' is not " + expected);
    }
}
