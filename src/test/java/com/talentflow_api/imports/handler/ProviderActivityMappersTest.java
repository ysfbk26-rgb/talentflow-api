package com.talentflow_api.imports.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.parsing.TabularFileReader;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ProviderActivityMappersTest {

    private static final String IFCAM_HEADER =
            "ExternalId;Employee code;ID;Last Name;First name;Date of Job entry - UTC Date;Date archivage;PresenceWitness;Eligibility;Email address;Contrat;Poste;Domaine;Str. niv 3;Str. niv 4;Str. niv 5;Str. niv 6;Str. niv 7;Manager;N+2;Code;Grouping code;Formation;Version;Learning mode;Import Name;ExternalId (Import code);Session;Session créée par;Modalité d'inscription;Start of registration;End of registration;Nbre mails;Success;Date de la première complétude;Meilleur score %;1er succès;Progression %;1ère complétude;Temps passé (min);Durée estimée (en minutes);Nbre accès;Dernier accès;Nbre d'inscriptions";

    private static SourceRecord first(String fileName, String content) {
        return TabularFileReader.read(fileName, content.getBytes(StandardCharsets.UTF_8))
                .records()
                .getFirst();
    }

    @Test
    void ifcamCompletionUsesFirstCompletionAndMinutesBecomeHours() {
        SourceRecord row = first(
                "ifcam.csv",
                IFCAM_HEADER + "\r\n"
                        + "H8001156;X001032;martim.teixeira.01032@example.invalid;Teixeira;Martim;;20/05/2025;Present;GROFA4;Martim.Teixeira.01032@example.invalid;;Consultant;KLx;CAPS (KLx);;;;;Santiago Oliveira;;FOR-3194-ML;FOR-3194;RGPD;;CA Group training (Compliance/regulatory);;;GECKO 3194-01;Daniel Lemos;Back office;16/10/2023;31/12/2023;1;;15/12/2023 15:29;;15/12/2023;100.0;15/12/2023;64;35;3;15/12/2023;1\r\n");

        ActivityData data = ProviderActivityMappers.ifcam(row);

        assertThat(data.provider()).isEqualTo(ProviderCode.IFCAM);
        assertThat(data.email()).isEqualTo("martim.teixeira.01032@example.invalid");
        assertThat(data.completed())
                .as("Success is blank but first completion exists")
                .isTrue();
        assertThat(data.completionAt()).isEqualTo(Instant.parse("2023-12-15T15:29:00Z"));
        assertThat(data.spentHours()).isEqualByComparingTo("1.0667");
        assertThat(data.estimatedDurationHours()).isEqualByComparingTo("0.5833");
        assertThat(data.catalogueContentId()).isEqualTo("FOR-3194");
        assertThat(data.providerContentId()).isEqualTo("FOR-3194-ML");
        assertThat(data.naturalKey())
                .isEqualTo("martim.teixeira.01032@example.invalid|FOR-3194-ML|GECKO 3194-01|16/10/2023");
    }

    @Test
    void ifcamWithoutFirstCompletionIsNotCompletedAndMissingHoursStayMissing() {
        SourceRecord row = first(
                "ifcam.csv",
                IFCAM_HEADER + "\r\n"
                        + "H8001156;X001032;a@example.invalid;T;M;;;Present;;a@example.invalid;;;;;;;;;;;FOR-5738-EN;FOR-5738;Data;;Online training;;;S1;R;Back office;17/10/2023;16/11/2023;1;Yes;;;;;;;25;;;1\r\n");

        ActivityData data = ProviderActivityMappers.ifcam(row);

        assertThat(data.completed())
                .as("Success=Yes alone is not completion evidence")
                .isFalse();
        assertThat(data.spentHours()).isNull();
        assertThat(data.activityDate()).hasToString("2023-10-17");
    }

    @Test
    void linkedInUsesCompletionTimestampAndViewedHours() {
        SourceRecord row = first(
                "li.csv",
                "Name,Email,Unique User ID,Content Name,Content Provider,Content Type,Content ID,Hours Viewed (LinkedIn Learning and Organization Content Only),Percent Completed,Started (PST/PDT),Last Viewed During Time Range (PST/PDT),Completed At (PST/PDT)\n"
                        + "Bruno Neves,bruno.neves.00736@example.invalid,LI-P00736,PM Foundations,LinkedIn,Course,774893,01:04:47,100%,\"10/28/26, 7:02 AM\",\"10/29/26, 1:40 AM\",\"10/29/26, 1:36 AM\"\n");

        ActivityData data = ProviderActivityMappers.linkedIn(row);

        assertThat(data.completed()).isTrue();
        assertThat(data.spentHours()).isEqualByComparingTo("1.0797");
        assertThat(data.progressPercent()).isEqualByComparingTo("100");
        assertThat(data.activityDate()).hasToString("2026-10-29");
        assertThat(data.naturalKey()).isEqualTo("bruno.neves.00736@example.invalid|774893|10/28/26, 7:02 AM");
    }

    private static final String PS_HEADER =
            "AccountName,TeamName,FirstName,LastName,Email,Note,StartDate,ContentType,ContentId,ContentName,ContentDuration,LastViewDate,Year,Month,TotalHours,CompletionPercentage,Subjects,UserType,RoleType\n";

    @Test
    void pluralsightScalesFractionAndOnlyRawOneIsComplete() {
        ActivityData complete = ProviderActivityMappers.pluralsight(
                first(
                        "ps.csv",
                        PS_HEADER
                                + "KLx,CACIB,Teresa,Reis,teresa.reis.00941@example.invalid,,2026-06-01,Video,39455cea,Debug,0.90878703,2026-10-01,2026,10,0.09777778,1,GitHub,Licensed,Learner\n"));
        ActivityData half = ProviderActivityMappers.pluralsight(
                first(
                        "ps.csv",
                        PS_HEADER
                                + "KLx,CACIB,Lara,Azevedo,lara@example.invalid,,2026-06-01,Video,7184f11a,Docker,3.8,2026-10-01,2026,10,0.04222222,0.5,Docker,Licensed,Learner\n"));

        assertThat(complete.completed()).isTrue();
        assertThat(complete.progressPercent()).isEqualByComparingTo("100");
        assertThat(complete.spentHours()).as("TotalHours, not ContentDuration").isEqualByComparingTo("0.0978");
        assertThat(half.completed()).isFalse();
        assertThat(half.progressPercent()).isEqualByComparingTo("50");
        assertThat(half.naturalKey()).endsWith("|7184f11a|2026-10");
    }

    @Test
    void pluralsightRejectsOutOfRangeFraction() {
        SourceRecord row = first(
                "ps.csv",
                PS_HEADER
                        + "KLx,CACIB,Lara,Azevedo,lara@example.invalid,,2026-06-01,Video,x,Docker,3.8,2026-10-01,2026,10,0.1,1.5,Docker,Licensed,Learner\n");

        assertThatThrownBy(() -> ProviderActivityMappers.pluralsight(row))
                .isInstanceOf(InvalidRowException.class)
                .extracting(e -> ((InvalidRowException) e).getCode())
                .isEqualTo(ImportDiagnosticCode.OUT_OF_RANGE);
    }
}
