package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.Level2IntakeStore.Commission;
import java.util.*;
import java.util.regex.Pattern;

/** Conservative best effort over explicit evidence only. Does not parse attachment measurements. */
public final class Level2EmailMatching {
    private static final Pattern CASE = Pattern.compile("(?i)\\b(?:case|job)\\s*(?:id|number|no\\.?)?\\s*[:#]\\s*([A-Za-z0-9][A-Za-z0-9./_-]{0,99})(?![A-Za-z0-9./_-])");
    private Level2EmailMatching() {}
    public static String caseSuggestion(String text) {
        Set<String> found = new HashSet<>();
        var matcher = CASE.matcher(text);
        while (matcher.find()) found.add(matcher.group(1));
        return found.size() == 1 ? found.iterator().next() : null;
    }
    public static Optional<Commission> suggest(List<Commission> candidates, String domain, String text) {
        if (caseSuggestion(text) == null) return Optional.empty();
        return unique(candidates.stream().filter(c -> domainMatches(c, domain)).toList());
    }
    public static Optional<Commission> attachment(List<Commission> candidates, String domain, String subject) {
        return unique(candidates.stream().filter(c -> domainMatches(c, domain) && c.caseId() != null
                && !c.caseId().isBlank() && Pattern.compile("(?<![\\p{L}\\p{N}./_-])" + Pattern.quote(c.caseId())
                + "(?![\\p{L}\\p{N}./_-])").matcher(subject).find()).toList());
    }
    private static Optional<Commission> unique(List<Commission> values) {
        return values.size() == 1 ? Optional.of(values.getFirst()) : Optional.empty();
    }
    public static boolean domainMatches(Commission c, String domain) {
        if (domain == null || domain.isEmpty()) return false;
        int at = c.requestEmail().lastIndexOf('@');
        return at > 0 && c.requestEmail().substring(at + 1).equalsIgnoreCase(domain);
    }
}
