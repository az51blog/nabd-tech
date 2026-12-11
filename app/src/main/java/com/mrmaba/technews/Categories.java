package com.mrmaba.technews;

import java.util.Locale;

/**
 * The five tabs. A story is classified from its title and its outlet name;
 * anything that does not clearly fit stays in "الكل" only.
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

    private Categories() {
    }

    public static Category classify(NewsItem item) {
        String text = ((item.title == null ? "" : item.title) + " " + (item.source == null ? "" : item.source))
                .toLowerCase(Locale.ROOT);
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
