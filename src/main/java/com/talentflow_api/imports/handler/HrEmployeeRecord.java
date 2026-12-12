package com.talentflow_api.imports.handler;

import com.talentflow_api.common.text.Emails;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.organization.domain.EmployeeType;
import com.talentflow_api.organization.domain.Gender;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Normalized KLx360 / contract-history person row. Both files share the 34 HR headers literally.
 */
record HrEmployeeRecord(
        String fullName,
        String shortName,
        EmployeeType employeeType,
        String internalKlxCode,
        String externalKlxCode,
        String organization,
        String businessUnit,
        String otherBu,
        String team,
        String otherTeam,
        String email,
        String emailKlx,
        String clientEmail,
        String profile,
        String seniority,
        LocalDate entryDate,
        LocalDate internalizationDate,
        LocalDate leaveDate,
        String windowsAccount,
        String hrRole,
        String managerName,
        String managerEmail,
        String frenchSpeaker,
        String englishSpeaker,
        String portugueseSpeaker,
        LocalDate dateOfBirth,
        Gender gender,
        String nationality,
        String hardSkills,
        String softSkills,
        String jobTitle,
        String commentary,
        Boolean active,
        Boolean invited) {

    static final List<String> HEADERS = List.of(
            "Full Name",
            "Short Name",
            "Employee Type",
            "Internal KLx",
            "External KLx",
            "Organization",
            "Business Unit",
            "Other BU",
            "Team",
            "Other Team",
            "Email",
            "Email K Lx",
            "Client Email",
            "Profile",
            "Seniority",
            "Entry Date",
            "Internalization Date",
            "Leave Date",
            "Windows",
            "Role",
            "Manager",
            "Manager Email",
            "French Speaker",
            "English Speaker",
            "Portuguese Speaker",
            "Date Of Birth",
            "Gender",
            "Nationality",
            "Hard Skills",
            "Soft Skills",
            "Job Title",
            "Commentary",
            "Is Active",
            "Is Invited");

    static HrEmployeeRecord from(SourceRecord record) {
        return new HrEmployeeRecord(
                record.get("Full Name"),
                record.get("Short Name"),
                employeeType(record.get("Employee Type")),
                record.get("Internal KLx"),
                record.get("External KLx"),
                record.get("Organization"),
                record.get("Business Unit"),
                record.get("Other BU"),
                record.get("Team"),
                record.get("Other Team"),
                Emails.normalizeOrNull(record.get("Email")),
                Emails.normalizeOrNull(record.get("Email K Lx")),
                Emails.normalizeOrNull(record.get("Client Email")),
                record.get("Profile"),
                record.get("Seniority"),
                CellValues.date(record, "Entry Date"),
                CellValues.date(record, "Internalization Date"),
                CellValues.date(record, "Leave Date"),
                record.get("Windows"),
                record.get("Role"),
                record.get("Manager"),
                Emails.normalizeOrNull(record.get("Manager Email")),
                record.get("French Speaker"),
                record.get("English Speaker"),
                record.get("Portuguese Speaker"),
                CellValues.date(record, "Date Of Birth"),
                gender(record.get("Gender")),
                record.get("Nationality"),
                record.get("Hard Skills"),
                record.get("Soft Skills"),
                record.get("Job Title"),
                record.get("Commentary"),
                CellValues.bool(record, "Is Active"),
                CellValues.bool(record, "Is Invited"));
    }

    /** Stable person key: the first non-empty HR email in Email K Lx, Email, Client Email order. */
    String personReference() {
        return Stream.of(emailKlx, email, clientEmail)
                .filter(value -> value != null)
                .findFirst()
                .orElse(null);
    }

    List<String> emails() {
        return Stream.of(emailKlx, email, clientEmail)
                .filter(value -> value != null)
                .distinct()
                .toList();
    }

    static EmployeeType employeeType(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "internal" -> EmployeeType.INTERNAL;
            case "external" -> EmployeeType.EXTERNAL;
            default -> throw new InvalidRowException("Column 'Employee Type' value '" + value + "' is not supported");
        };
    }

    static Gender gender(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "male" -> Gender.MALE;
            case "female" -> Gender.FEMALE;
            default -> throw new InvalidRowException("Column 'Gender' value '" + value + "' is not supported");
        };
    }
}
