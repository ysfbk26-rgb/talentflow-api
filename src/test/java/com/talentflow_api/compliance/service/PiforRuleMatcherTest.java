package com.talentflow_api.compliance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.compliance.service.PiforRuleMatcher.Rule;
import java.util.List;
import org.junit.jupiter.api.Test;

class PiforRuleMatcherTest {

    private final PiforRuleMatcher matcher = new PiforRuleMatcher(List.of(
            new Rule(80, "KLx_Ext", null, ".*", "KLx-ext (W/o CACIB)", List.of("GRTASA|GRGDP1")),
            new Rule(10, "KLx_Int", "Corporate Services", "head of|codir", "CS - Risk (HeadOf)", List.of("A")),
            new Rule(20, "KLx_Int", "Corporate Services", "risk.*assistant", "CS - Risk (Assistant)", List.of("A")),
            new Rule(25, "KLx_Int", "CACIB", "prm", "PRM CACIB", List.of("A")),
            new Rule(30, "KLx_Int", null, "head of|prm|sourcing|facilities|procurement", "HeadOf+PRM", List.of("A")),
            new Rule(40, "KLx_Int", "Corporate Services", ".*", "CS-All", List.of("A")),
            new Rule(50, "KLx_Int", "CACIB", ".*", "Operational CACIB", List.of("A")),
            new Rule(60, "KLx_Int", null, ".*", "Operational (w/o CACIB)", List.of("A")),
            new Rule(70, "KLx_Ext", "CACIB", ".*", "KLx-ext CACIB", List.of("A"))));

    private String group(String category, String bu, String role) {
        return matcher.match(category, bu, role).map(Rule::targetGroup).orElse(null);
    }

    @Test
    void priorityOrderAndCaseInsensitiveRoleRegex() {
        assertThat(group("KLx_Int", "Corporate Services", "HEAD OF Finance")).isEqualTo("CS - Risk (HeadOf)");
        assertThat(group("KLx_Int", "Corporate Services", "Risk Management Assistant"))
                .isEqualTo("CS - Risk (Assistant)");
        assertThat(group("KLx_Int", "CACIB", "Senior PRM")).isEqualTo("PRM CACIB");
        assertThat(group("KLx_Int", "LCL", "Procurement Officer")).isEqualTo("HeadOf+PRM");
        assertThat(group("KLx_Int", "Corporate Services", "Accountant")).isEqualTo("CS-All");
        assertThat(group("KLx_Int", "CACIB", "Developer")).isEqualTo("Operational CACIB");
        assertThat(group("KLx_Int", "LCL", null)).isEqualTo("Operational (w/o CACIB)");
        assertThat(group("KLx_Ext", "CACIB", "Developer")).isEqualTo("KLx-ext CACIB");
        assertThat(group("KLx_Ext", "CAGIP", "")).isEqualTo("KLx-ext (W/o CACIB)");
    }

    @Test
    void codesAreTrimmedDeduplicatedAndSorted() {
        Rule rule = new Rule(1, "KLx_Int", null, ".*", "g", List.of(" GRTASA | GRGDP1|GRTASA||GRCOQ1 "));
        assertThat(rule.normalizedCodes()).containsExactly("GRCOQ1", "GRGDP1", "GRTASA");
    }

    @Test
    void noMatchGivesEmpty() {
        PiforRuleMatcher onlyCacib =
                new PiforRuleMatcher(List.of(new Rule(1, "KLx_Int", "CACIB", ".*", "g", List.of())));
        assertThat(onlyCacib.match("KLx_Int", "LCL", "x")).isEmpty();
    }
}
