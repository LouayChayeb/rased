package com.rased.screening.accuracy;

import com.rased.screening.accuracy.NameBank.Name;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Builds the synthetic labelled set of name pairs (US-12, T-1.8): 600 true matches and 600 true
 * non-matches, from {@link NameBank}. Seeded, so the output is identical on every run; {@code
 * LabelledSetTest} checks that the committed CSV equals a fresh generation.
 *
 * <p>After changing the generator or {@link NameBank}, rewrite the file with {@code ./mvnw test
 * -Dtest=LabelledSetTest -Dregenerate=true}.
 *
 * <p>Kinds of pairs, so results can be broken down:
 *
 * <ul>
 *   <li>Matches: arabic_vs_latin, spelling_variant, swapped_order, typo, father_dropped, title_added.
 *   <li>Non-matches: different_person, same_given_name, same_family_name, similar_given_name,
 *       father_and_son, common_names_only.
 * </ul>
 */
public final class LabelledSetGenerator {

    static final Path FILE = Path.of("src/test/resources/screening/labelled-pairs.csv");
    private static final long SEED = 42L;
    private static final String[] SON_OF = {"ben", "bin", "Ben", "BIN", "ibn"};
    private static final String[] DAUGHTER_OF = {"bint", "bent", "Bint"};
    private static final String[] TITLES = {"Dr.", "Sheikh", "Haj", "Mr.", "Prof."};

    /** One labelled pair. */
    record Pair(String nameA, String nameB, boolean match, String kind) {}

    /** A synthetic person: given name, optional father's name, family name. */
    private record Person(Name given, Name father, Name family) {}

    private final Random random = new Random(SEED);
    private final List<Name> givenNames = new ArrayList<>();

    public LabelledSetGenerator() {
        givenNames.addAll(NameBank.MALE);
        givenNames.addAll(NameBank.COMPOUND_MALE);
        givenNames.addAll(NameBank.FEMALE);
    }

    List<Pair> generate() {
        var pairs = new ArrayList<Pair>();
        for (int i = 0; i < 100; i++) {
            Person p = person();
            pairs.add(new Pair(arabic(p), latin(p), true, "arabic_vs_latin"));
            pairs.add(new Pair(latin(p), latin(p), true, "spelling_variant"));
            pairs.add(new Pair(listStyle(p), latin(p), true, "swapped_order"));
            String clean = latin(p);
            pairs.add(new Pair(clean, typo(clean), true, "typo"));
            pairs.add(new Pair(latin(p), latinWithoutFather(p), true, "father_dropped"));
            pairs.add(new Pair(pick(TITLES) + " " + latin(p), latin(p), true, "title_added"));
        }
        for (int i = 0; i < 200; i++) {
            Person a = person();
            Person b = otherPerson(a);
            pairs.add(new Pair(latin(a), latin(b), false, "different_person"));
        }
        for (int i = 0; i < 150; i++) {
            Person a = person();
            Person b =
                    new Person(a.given(), otherThan(a.father(), NameBank.MALE), otherThan(a.family(), NameBank.FAMILY));
            pairs.add(new Pair(latin(a), latinMaybeArabic(b), false, "same_given_name"));
        }
        for (int i = 0; i < 150; i++) {
            Person a = person();
            Person b = new Person(otherThan(a.given(), givenNames), otherThan(a.father(), NameBank.MALE), a.family());
            pairs.add(new Pair(latin(a), latinMaybeArabic(b), false, "same_family_name"));
        }
        List<Name[]> similar = List.of(
                new Name[] {byArabic("محمد"), byArabic("محمود")}, new Name[] {byArabic("حسن"), byArabic("حسين")});
        for (int i = 0; i < 60; i++) {
            Name[] s = similar.get(i % similar.size());
            Name family = pick(NameBank.FAMILY);
            Person a = new Person(s[0], null, family);
            Person b = new Person(s[1], null, family);
            pairs.add(new Pair(latin(a), latin(b), false, "similar_given_name"));
        }
        for (int i = 0; i < 40; i++) {
            Name fathersName = pick(NameBank.MALE);
            Name grandfathersName = otherThan(fathersName, NameBank.MALE);
            Person father = new Person(fathersName, grandfathersName, pick(NameBank.FAMILY));
            Person son = new Person(grandfathersName, fathersName, father.family()); // named after his grandfather
            pairs.add(new Pair(latin(father), latin(son), false, "father_and_son"));
        }
        // Added after the load test (T-6.1, thresholds-v4): two different people who share only
        // very common given and father's names ("Mohamed Ben Ali Trabelsi" and "Muhammad bin Ali
        // Gharbi"). Against the real lists, ordinary payments were held for exactly this. Appended
        // last so the pairs above stay the same.
        List<Name> common = List.of(
                byArabic("محمد"),
                byArabic("أحمد"),
                byArabic("علي"),
                byArabic("حسن"),
                byArabic("حسين"),
                byArabic("إبراهيم"));
        for (int i = 0; i < 100; i++) {
            Name given = pick(common);
            Name father = otherThan(given, common);
            Person a = new Person(given, father, pick(NameBank.FAMILY));
            Person b = new Person(given, father, otherThan(a.family(), NameBank.FAMILY));
            pairs.add(new Pair(latin(a), latinMaybeArabic(b), false, "common_names_only"));
        }
        return pairs;
    }

    static String toCsv(List<Pair> pairs) {
        var out = new StringBuilder("id,name_a,name_b,label,kind\n");
        int id = 1;
        for (Pair p : pairs) {
            out.append(id++)
                    .append(',')
                    .append(quote(p.nameA()))
                    .append(',')
                    .append(quote(p.nameB()))
                    .append(',')
                    .append(p.match() ? 1 : 0)
                    .append(',')
                    .append(p.kind())
                    .append('\n');
        }
        return out.toString();
    }

    private static String quote(String s) {
        return '"' + s.replace("\"", "\"\"") + '"';
    }

    private Person person() {
        Name father = random.nextInt(3) == 0 ? null : pick(NameBank.MALE);
        return new Person(pick(givenNames), father, pick(NameBank.FAMILY));
    }

    private Person otherPerson(Person a) {
        return new Person(
                otherThan(a.given(), givenNames),
                a.father() == null ? null : otherThan(a.father(), NameBank.MALE),
                otherThan(a.family(), NameBank.FAMILY));
    }

    private String arabic(Person p) {
        var parts = new ArrayList<String>();
        parts.add(p.given().arabic());
        if (p.father() != null) {
            parts.add(isFemale(p) ? "بنت" : "بن");
            parts.add(p.father().arabic());
        }
        parts.add(p.family().arabic());
        return String.join(" ", parts);
    }

    private String latin(Person p) {
        var parts = new ArrayList<String>();
        parts.add(spelling(p.given()));
        if (p.father() != null) {
            parts.add(connector(p));
            parts.add(spelling(p.father()));
        }
        parts.add(spelling(p.family()));
        return casing(String.join(" ", parts));
    }

    private String latinWithoutFather(Person p) {
        return casing(spelling(p.given()) + " " + spelling(p.family()));
    }

    private String latinMaybeArabic(Person p) {
        return random.nextInt(4) == 0 ? arabic(p) : latin(p);
    }

    /** "TRABELSI, Mohamed Ben Ali": family name first, as many lists print it. */
    private String listStyle(Person p) {
        String given =
                spelling(p.given()) + (p.father() == null ? "" : " " + connector(p) + " " + spelling(p.father()));
        return spelling(p.family()).toUpperCase(Locale.ROOT) + ", " + given;
    }

    /** One keyboard-style mistake in one token: swap, drop or double a letter. */
    private String typo(String name) {
        String[] tokens = name.split(" ");
        int t = longestTokenIndex(tokens);
        String token = tokens[t];
        int i = 1 + random.nextInt(token.length() - 2);
        tokens[t] = switch (random.nextInt(3)) {
            case 0 -> token.substring(0, i) + token.charAt(i + 1) + token.charAt(i) + token.substring(i + 2);
            case 1 -> token.substring(0, i) + token.substring(i + 1);
            default -> token.substring(0, i) + token.charAt(i) + token.substring(i);
        };
        return String.join(" ", tokens);
    }

    private static int longestTokenIndex(String[] tokens) {
        int best = 0;
        for (int i = 1; i < tokens.length; i++) {
            if (tokens[i].length() > tokens[best].length()) {
                best = i;
            }
        }
        return best;
    }

    private String connector(Person p) {
        return pick(isFemale(p) ? DAUGHTER_OF : SON_OF);
    }

    private static boolean isFemale(Person p) {
        return NameBank.FEMALE.contains(p.given());
    }

    private String spelling(Name n) {
        return n.latin().get(random.nextInt(n.latin().size()));
    }

    private String casing(String s) {
        return switch (random.nextInt(3)) {
            case 0 -> s.toUpperCase(Locale.ROOT);
            case 1 -> s.toLowerCase(Locale.ROOT);
            default -> s;
        };
    }

    private <T> T pick(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }

    private String pick(String[] values) {
        return values[random.nextInt(values.length)];
    }

    private Name otherThan(Name not, List<Name> from) {
        Name n;
        do {
            n = pick(from);
        } while (n.equals(not));
        return n;
    }

    private static Name byArabic(String arabic) {
        return NameBank.MALE.stream()
                .filter(n -> n.arabic().equals(arabic))
                .findFirst()
                .orElseThrow();
    }
}
