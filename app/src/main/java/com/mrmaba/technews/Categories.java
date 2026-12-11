package com.mrmaba.technews;

import java.util.Locale;

/**
 * The five tabs. A story is classified from its title and its outlet name.
 *
 * Two rules matter for what he sees:
 * - Film-festival, awards and box-office stories are not technology news, so they
 *   are dropped instead of landing in a tab.
 * - "الكل" is the technology list, so an aggregated story needs a real technology
 *   signal to appear there. A film or series story without one lives only in the
 *   films tab.
 */
public final class Categories {

    public enum Category {
        ALL("all", "الكل"),
        AI("ai", "الذكاء الاصطناعي"),
        PHONES("phones", "الموبايلات"),
        DEV("dev", "التطوير"),
        SCREEN("screen", "أفلام ومسلسلات");

        public final String id;
        public final String label;

        Category(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public static Category byId(String id) {
            for (Category category : values()) {
                if (category.id.equals(id)) {
                    return category;
                }
            }
            return ALL;
        }
    }

    private static final String[] AI = {
            "ذكاء اصطناعي", "ذكاء الاصطناعي", "الذكاء الاصطناعى", "ai ", "ai-", "chatgpt", "شات جي بي تي",
            "جيميناي", "gemini", "كوبايلوت", "copilot", "أوبن إيه آي", "openai", "نموذج لغوي", "نماذج لغوية",
            "تعلم آلي", "machine learning", "روبوت", "روبوتات", "أنثروبيك", "anthropic", "كلود", "claude",
            "ميدجورني", "midjourney", "deepseek", "ديف سيك", "إنفيديا", "nvidia", "خوارزمية", "خوارزميات",
            "أتمتة", "بيانات ضخمة", "شبكات عصبية", "gpt", "llm", "meta ai", "grok", "جروك"
    };

    private static final String[] PHONES = {
            "هاتف", "هواتف", "موبايل", "جوال", "أندرويد", "اندرويد", "android", "أيفون", "آيفون", "ايفون", "iphone",
            "سامسونج", "samsung", "galaxy", "شاومي", "xiaomi", "هواوي", "huawei", "أوبو", "oppo", "ريلمي", "realme",
            "بيكسل", "pixel", "ون بلس", "oneplus", "فيفو", "vivo", "هونر", "honor", "بطارية", "شاشة", "كاميرا",
            "شريحة", "معالج", "سنابدراجون", "snapdragon", "ميدياتك", "mediatek", "إكسسوارات", "شاحن", "5g", "ios"
    };

    private static final String[] DEV = {
            "تطبيق", "تطبيقات", "برمجة", "مبرمج", "مبرمجين", "مطور", "مطورين", "تطوير", "كود", "أكواد", "api",
            "sdk", "جيت هاب", "github", "أندرويد ستوديو", "android studio", "بايثون", "python", "جافا", "java",
            "kotlin", "كوتلن", "flutter", "فلاتر", "react", "مكتبة", "إطار عمل", "قواعد بيانات", "سيرفر",
            "متجر جوجل بلاي", "جوجل بلاي", "play store", "تحديث النظام", "ويندوز", "windows", "لينكس", "linux",
            "ذكاء اصطناعي للمطورين", "أدوات المطورين", "بيئة تطوير"
    };

    private static final String[] SCREEN = {
            "فيلم", "أفلام", "افلام", "مسلسل", "مسلسلات", "سينما", "سينمائي", "خيال علمي", "sci-fi", "scifi",
            "نتفليكس", "netflix", "شاهد", "ديزني", "disney", "هوليوود", "مخرج", "مخرجين", "بطل العمل",
            "موسم", "حلقات", "أنيميشن", "انيميشن", "مارفل", "marvel", "dc ", "وارنر", "بيكسار", "pixar",
            "جائزة أوسكار", "أوسكار", "مهرجان سينمائي", "ترايلر", "تريلر", "الخيال العلمي", "دراما", "إثارة"
    };

    /** Words that name a film or a series. */
    private static final String[] FILM_CORE = {
            "فيلم", "أفلام", "افلام", "مسلسل", "مسلسلات", "سينما", "سينمائي", "دراما", "هوليوود"
    };

    /**
     * Film-business words. A story that names a film or series and also carries one of
     * these is festival, awards or box-office news rather than technology, so it is
     * dropped instead of filling a tab.
     */
    private static final String[] FILM_BUSINESS = {
            "مهرجان", "جائزة", "جوائز", "شباك التذاكر", "إيرادات", "ايرادات", "أوسكار", "صناعة السينما",
            "نقد سينمائي", "نجوم الفن", "مسابقة رسمية", "وزير الثقافة", "نقاد السينما"
    };

    /**
     * Signals that a film or series story is really about technology, platforms or
     * streaming. Only these keep a screen story in "الكل".
     */
    private static final String[] TECH_SIGNAL = {
            "ذكاء اصطناعي", "ذكاء الاصطناعي", "تقنية", "تقني", "تطبيق", "منصة", "منصات", "رقمي", "إنترنت",
            "انترنت", "أونلاين", "اونلاين", "ستريمنج", "streaming", "هاتف", "جوال", "روبوت", "بيانات",
            "خوارزمية", "تحديث", "ios", "android", "أندرويد", "اندرويد", "google", "جوجل", "آبل", "ابل",
            "apple", "مايكروسوفت", "microsoft", "ميتا", "meta", "openai", "chatgpt", "نتفليكس", "netflix",
            "شاهد نت", "shahid", "ديزني", "disney", "برايم", "prime video", "hbo", "osn", "يوتيوب", "youtube",
            "واقع افتراضي", "vr ", "cgv", "مؤثرات بصرية"
    };

    private Categories() {
    }

    public static Category classify(NewsItem item) {
        String text = lower(item.title, item.source);
        if (isFilmBusiness(text)) {
            return Category.ALL;
        }
        int ai = hits(text, AI);
        int phones = hits(text, PHONES);
        int dev = hits(text, DEV);
        int screen = hits(text, SCREEN);

        Category best = Category.ALL;
        int bestScore = 0;
        if (ai > bestScore) {
            best = Category.AI;
            bestScore = ai;
        }
        if (phones > bestScore) {
            best = Category.PHONES;
            bestScore = phones;
        }
        if (dev > bestScore) {
            best = Category.DEV;
            bestScore = dev;
        }
        if (screen > bestScore) {
            best = Category.SCREEN;
            bestScore = screen;
        }
        if (best == Category.ALL) {
            Category hinted = Category.byId(item.hint);
            if (hinted != Category.ALL) {
                best = hinted;
            }
        }
        return best;
    }

    /** True when the story belongs to one of the tabs rather than "الكل" only. */
    public static boolean isOnTopic(NewsItem item) {
        return classify(item) != Category.ALL;
    }

    /**
     * Whether a story belongs in "الكل". Direct Arabic outlets are technology sites,
     * so everything they publish shows. An aggregated story shows only when it lands
     * in a technology tab, or when it is a film story that is really about platforms
     * or streaming.
     */
    public static boolean showsInAll(NewsItem item) {
        if (!item.aggregated) {
            return true;
        }
        Category category = classify(item);
        if (category == Category.ALL) {
            return false;
        }
        if (category == Category.SCREEN) {
            return hits(lower(item.title, item.source), TECH_SIGNAL) > 0;
        }
        return true;
    }

    /** True when the title names a film or series and is about the film business. */
    private static boolean isFilmBusiness(String text) {
        return hits(text, FILM_CORE) > 0 && hits(text, FILM_BUSINESS) > 0;
    }

    private static String lower(String title, String source) {
        return ((title == null ? "" : title) + " " + (source == null ? "" : source)).toLowerCase(Locale.ROOT);
    }

    private static int hits(String text, String[] words) {
        int count = 0;
        for (String word : words) {
            if (text.contains(word)) {
                count++;
            }
        }
        return count;
    }
}
