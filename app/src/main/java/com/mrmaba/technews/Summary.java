package com.mrmaba.technews;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A three-line Arabic summary taken from the article's own text.
 *
 * The reader already downloads the publisher page for its picture, so the same HTML
 * is reused here: the article body is pulled out of article/main/paragraphs, the
 * sentences are cleaned and scored, and the two or three most informative ones are
 * returned in their original order. No network call, no key, no service.
 *
 * Plain JDK code, so the exact class that runs on the phone can be run and judged
 * on a desktop.
 */
public final class Summary {

    private static final Pattern SCRIPT = Pattern.compile(
            "<(script|style|noscript|svg|form)\\b.*?</\\1>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern ARTICLE = Pattern.compile(
            "<article\\b.*?</article>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MAIN = Pattern.compile(
            "<main\\b.*?</main>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern PARAGRAPH = Pattern.compile(
            "<p\\b[^>]*>(.*?)</p>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0]+");
    private static final Pattern DIACRITICS = Pattern.compile("[\\u064B-\\u0652\\u0670\\u0640]");
    private static final Pattern SENTENCE_SPLIT = Pattern.compile("(?<=[.!?\\u061F\\u06D4])\\s+|\\n+");

    /** Captions, credits and photo furniture, never part of a summary. */
    private static final String[] NOISE = {
            "صورة أرشيفية", "أرشيفية", "تصوير", "رويترز", "أ ف ب", "ا ف ب", "أسوشيتد برس", "getty",
            "afp", "reuters", "ap photo", "اقرأ أيضا", "اقرأ أيضاً", "موضوعات متعلقة", "اقرأ المزيد",
            "تابعونا", "اشترك", "جميع الحقوق محفوظة", "شاهد أيضا", "شاهد أيضاً",
            "الأكثر قراءة", "قد يعجبك", "موضوعات ذات صلة", "المزيد من", "اقرأ على", "newsletter"
    };

    private static final Set<String> STOPWORDS = new HashSet<>(Arrays.asList(
            "من", "في", "على", "الى", "إلى", "عن", "مع", "هذا", "هذه", "ذلك", "التي", "الذي", "الذين",
            "كان", "كانت", "يكون", "أن", "إن", "لا", "ما", "بعد", "قبل", "بين", "كل", "أو", "او", "ثم",
            "قد", "كما", "هو", "هي", "هم", "نحن", "لكن", "حتى", "عند", "خلال", "ضد", "دون", "غير",
            "and", "the", "for", "with", "that", "this", "from", "have", "has", "was", "were"
    ));

    /** Roughly three lines of Arabic at the row's text size. */
    private static final int MAX_LENGTH = 260;

    private Summary() {
    }

    /** Cut at a word boundary and mark the cut, rather than ending mid-word. */
    static String trimTo(String text, int limit) {
        if (text.length() <= limit) {
            return text;
        }
        String cut = text.substring(0, limit);
        int space = cut.lastIndexOf(' ');
        int comma = cut.lastIndexOf('\u060C');
        int at = Math.max(space, comma);
        if (at < limit / 2) {
            at = limit;
        }
        return cut.substring(0, at).trim() + "\u2026";
    }

    /** The summary, or null when the page does not yield something worth showing. */
    public static String of(String html, String title) {
        if (html == null || html.isEmpty()) {
            return null;
        }
        List<String> sentences = sentences(html, title);
        if (sentences.isEmpty()) {
            return null;
        }
        List<String> chosen = pick(sentences, title);
        if (chosen.isEmpty()) {
            return null;
        }
        // Three lines on a phone is about 260 characters; anything longer is a
        // paragraph pretending to be a summary.
        StringBuilder out = new StringBuilder();
        for (String sentence : chosen) {
            String candidate = out.length() == 0 ? sentence : out + " \u00B7 " + sentence;
            if (candidate.length() > MAX_LENGTH && out.length() > 0) {
                break;
            }
            out.setLength(0);
            out.append(candidate);
        }
        String text = trimTo(out.toString(), MAX_LENGTH);
        return text.length() < 60 ? null : text;
    }

    /** Article sentences, in document order, cleaned and length-filtered. */
    static List<String> sentences(String html, String title) {
        String scope = html;
        Matcher article = ARTICLE.matcher(html);
        if (article.find()) {
            scope = article.group();
        } else {
            Matcher main = MAIN.matcher(html);
            if (main.find()) {
                scope = main.group();
            }
        }
        scope = COMMENT.matcher(scope).replaceAll(" ");
        scope = SCRIPT.matcher(scope).replaceAll(" ");

        List<String> paragraphs = new ArrayList<>();
        Matcher p = PARAGRAPH.matcher(scope);
        while (p.find()) {
            String text = clean(p.group(1));
            // A paragraph of link titles is not prose: it is a menu of other stories.
            if (text.length() >= 120 && !isNoise(text) && !isLinkList(text)) {
                paragraphs.add(text);
            }
        }
        if (paragraphs.isEmpty()) {
            return new ArrayList<>();
        }

        List<String> out = new ArrayList<>();
        for (String paragraph : paragraphs) {
            for (String raw : SENTENCE_SPLIT.split(paragraph)) {
                String sentence = raw.trim();
                if (sentence.length() < 40 || sentence.length() > 220) {
                    continue;
                }
                if (isNoise(sentence) || repeatsTitle(sentence, title)) {
                    continue;
                }
                out.add(sentence);
            }
        }
        return out;
    }

    /** Two or three sentences: the lead when it is clean, otherwise the best scored. */
    static List<String> pick(List<String> sentences, String title) {
        List<String> chosen = new ArrayList<>();
        // A clean first paragraph is what an editor would have written as the summary.
        if (!sentences.isEmpty() && sentences.get(0).length() <= 220) {
            chosen.add(sentences.get(0));
        }
        if (sentences.size() <= chosen.size()) {
            return chosen;
        }

        Map<String, Integer> frequency = new HashMap<>();
        for (String sentence : sentences) {
            for (String word : words(sentence)) {
                frequency.put(word, frequency.getOrDefault(word, 0) + 1);
            }
        }
        int size = sentences.size();
        List<int[]> scored = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            String sentence = sentences.get(i);
            if (chosen.contains(sentence)) {
                continue;
            }
            double score = 0;
            List<String> words = words(sentence);
            for (String word : words) {
                score += frequency.getOrDefault(word, 0);
            }
            score = score / Math.sqrt(Math.max(words.size(), 1));
            // Earlier sentences carry the story; the very first is usually the lead.
            score *= 1.0 + (size - i) / (double) size;
            scored.add(new int[]{i, (int) Math.round(score * 100)});
        }
        scored.sort((a, b) -> Integer.compare(b[1], a[1]));

        List<Integer> picked = new ArrayList<>();
        for (int[] candidate : scored) {
            if (picked.size() >= 2) {
                break;
            }
            boolean tooSimilar = false;
            for (int already : picked) {
                if (similarity(sentences.get(already), sentences.get(candidate[0])) > 0.5) {
                    tooSimilar = true;
                    break;
                }
            }
            if (!tooSimilar) {
                picked.add(candidate[0]);
            }
        }
        List<Integer> order = new ArrayList<>();
        if (!chosen.isEmpty()) {
            order.add(0);
        }
        order.addAll(picked);
        order.sort(Integer::compareTo);

        List<String> result = new ArrayList<>();
        for (int index : order) {
            result.add(sentences.get(index));
        }
        return result;
    }

    static List<String> words(String sentence) {
        String normalised = normalise(sentence);
        List<String> out = new ArrayList<>();
        for (String word : normalised.split("[^\\p{L}\\p{N}]+")) {
            if (word.length() >= 3 && !STOPWORDS.contains(word)) {
                out.add(word);
            }
        }
        return out;
    }

    /** Alef and ya forms unified, diacritics and tatweel removed, for matching only. */
    static String normalise(String text) {
        String out = DIACRITICS.matcher(text).replaceAll("");
        out = out.replace('\u0623', '\u0627').replace('\u0625', '\u0627').replace('\u0622', '\u0627')
                .replace('\u0649', '\u064A').replace('\u0629', '\u0647');
        return out.toLowerCase(Locale.ROOT);
    }

    static double similarity(String a, String b) {
        List<String> first = words(a);
        List<String> second = words(b);
        if (first.isEmpty() || second.isEmpty()) {
            return 0;
        }
        int shared = 0;
        for (String word : first) {
            if (second.contains(word)) {
                shared++;
            }
        }
        return shared / (double) Math.min(first.size(), second.size());
    }

    static boolean repeatsTitle(String sentence, String title) {
        if (title == null || title.isEmpty()) {
            return false;
        }
        List<String> titleWords = words(title);
        if (titleWords.isEmpty()) {
            return false;
        }
        List<String> sentenceWords = words(sentence);
        int shared = 0;
        for (String word : titleWords) {
            if (sentenceWords.contains(word)) {
                shared++;
            }
        }
        return shared >= Math.max(3, titleWords.size() * 0.6);
    }

    /** Paragraphs made of several tiny fragments are navigation or related-story lists. */
    static boolean isLinkList(String text) {
        if (text.contains(" \u00B7 ") || text.contains("..")) {
            return true;
        }
        String[] parts = SENTENCE_SPLIT.split(text);
        if (parts.length < 2) {
            return false;
        }
        int shortParts = 0;
        for (String part : parts) {
            if (part.trim().length() < 70) {
                shortParts++;
            }
        }
        return shortParts > parts.length / 2;
    }

    private static boolean isNoise(String text) {
        String normalised = normalise(text);
        for (String noise : NOISE) {
            if (normalised.contains(normalise(noise))) {
                return true;
            }
        }
        return false;
    }

    private static String clean(String html) {
        String text = TAG.matcher(html).replaceAll(" ");
        text = text.replace("&nbsp;", " ").replace("&quot;", "\"").replace("&amp;", "&")
                .replace("&#8217;", "\u2019").replace("&laquo;", "\u00AB").replace("&raquo;", "\u00BB")
                .replace("&ldquo;", "\u201C").replace("&rdquo;", "\u201D").replace("&mdash;", "\u2014");
        text = text.replaceAll("&#(\\d+);", " ");
        return SPACES.matcher(text).replaceAll(" ").trim();
    }
}
