package org.solrmarc.mixin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.solrmarc.index.extractor.impl.custom.Mixin;

/**
 * Cleans 010 $a values before they go to lccn_lccn / lccn_a.
 *
 *   lccn_lccn_stored = 010a, custom_map(org.solrmarc.mixin.LccnMixin, filterLCCN), unique
 *
 * Designed so records whose LCCNs are already indexed correctly produce exactly the same output
 * as the old rule  map("([- 0-9]*[0-9Xx]).*=>$1")  and so don't need re-indexing:
 *
 *  1. Apply the old rule. If its output normalizes (as the lccn field type does) to a well-formed
 *     LCCN, emit it unchanged.
 *  2. Otherwise normalize the whole 010 $a. If that is a well-formed LCCN, emit it without its
 *     alphabetic prefix, matching how the old rule has always indexed prefixed LCCNs
 *     (this fixes "x 07911554", which the old rule turned into "x").
 *  Placeholders (00000000, 00000001, ...) are never emitted.
 *  3. Otherwise emit nothing: the value isn't an LCCN, and indexing it only adds junk terms
 *     like "x" or "e" that keyword searches then match.
 */
public class LccnMixin implements Mixin
{
    /** the indexing rule used up to now */
    private static final Pattern LEGACY = Pattern.compile("([- 0-9]*[0-9Xx]).*");

    /** a normalized LCCN: up to 3 letters, then 8 or 10 digits */
    private static final Pattern WELL_FORMED = Pattern.compile("[a-z]{0,3}([0-9]{8}(?:[0-9]{2})?)");

    /** placeholder numbers some records carry (e.g. "x 00000001") */
    private static final Pattern PLACEHOLDER = Pattern.compile("0+1?");

    /* same patterns as edu.umich.lib.converters.LCCNNormalizer, which the lccn field type uses */
    private static final Pattern TRAILING_SLASH = Pattern.compile("^(.*?)/.*$");
    private static final Pattern DASH = Pattern.compile("^(\\w+)(?:-(\\d+))?.*$");

    public static Collection<String> filterLCCN(Collection<String> values)
    {
        Collection<String> result = values instanceof Set ? new LinkedHashSet<String>() : new ArrayList<String>();
        for (String value : values)
        {
            String lccn = filterOne(value);
            if (lccn != null) result.add(lccn);
        }
        return result;
    }

    static String filterOne(String value)
    {
        if (value == null) return null;
        Matcher legacy = LEGACY.matcher(value);
        if (legacy.find())
        {
            String old = legacy.group(1);
            Matcher m = WELL_FORMED.matcher(normalize(old));
            if (m.matches() && !PLACEHOLDER.matcher(m.group(1)).matches()) return old;
        }
        Matcher m = WELL_FORMED.matcher(normalize(value));
        return m.matches() && !PLACEHOLDER.matcher(m.group(1)).matches() ? m.group(1) : null;
    }

    /** a copy of edu.umich.lib.converters.LCCNNormalizer.normalize (lucene-umich-solr-filters 6.0.0) */
    static String normalize(String s)
    {
        s = s.replaceAll("\\s+", "").toLowerCase();
        Matcher slash = TRAILING_SLASH.matcher(s);
        if (slash.matches()) s = slash.group(1);
        Matcher dash = DASH.matcher(s);
        if (!dash.matches()) return s;
        String left = dash.group(1), right = dash.group(2);
        if (right == null || right.length() == 0) return left;
        if (right.length() < 6) right = String.format("%06d", Integer.parseInt(right));
        return left + right;
    }
}
