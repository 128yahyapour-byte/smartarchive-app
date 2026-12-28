package com.smartarchive.tv.processing

import java.util.Locale

/**
 * Converts raw ML Kit image-labeling and object-detection output into a small, curated set of
 * Persian searchable tags: concrete labels, at most a few scene/category tags, and conservative
 * occasion tags that only fire when several visual cues agree. Pure Kotlin so it can be unit
 * tested on the JVM.
 */
object LabelIntelligence {
    private const val MAX_LABEL_LENGTH = 40
    private const val MAX_SPECIFIC_LABELS = 10
    private const val MAX_CATEGORIES = 3
    private const val MAX_OCCASIONS = 2
    private const val MIN_IMAGE_CONFIDENCE = 0.40f
    private const val MIN_UNKNOWN_CONFIDENCE = 0.50f
    private const val MIN_OBJECT_CONFIDENCE = 0.45f
    private const val MIN_CATEGORY_CONFIDENCE = 0.45f
    private const val MIN_OCCASION_CONFIDENCE = 0.72f
    private const val MIN_CUE_CONFIDENCE = 0.45f

    private const val PEOPLE = "افراد"
    private const val FOOD = "غذا و نوشیدنی"
    private const val NATURE = "طبیعت"
    private const val BEACH = "ساحل و دریا"
    private const val ANIMALS = "حیوانات"
    private const val VEHICLES = "وسایل نقلیه"
    private const val CITY = "شهر و ساختمان"
    private const val INDOOR = "فضای داخلی"
    private const val SPORTS = "ورزش"
    private const val MUSIC = "موسیقی"
    private const val CLOTHING = "پوشاک و لوازم شخصی"
    private const val ART = "هنر و سرگرمی"
    private const val BIRTHDAY = "تولد"
    private const val WEDDING = "عروسی"
    private const val PARTY = "مهمانی"
    private const val CHRISTMAS = "کریسمس"
    private const val HALLOWEEN = "هالووین"
    private const val GRADUATION = "فارغ‌التحصیلی"
    private const val YALDA = "یلدا"

    private val LABEL_MAP: Map<String, String?> = listOf(
        // COCO object-detection classes
        "person" to PEOPLE,
        "bicycle" to "دوچرخه",
        "car" to "خودرو",
        "motorcycle" to "موتورسیکلت",
        "airplane" to "هواپیما",
        "bus" to "اتوبوس",
        "train" to "قطار",
        "truck" to "کامیون",
        "boat" to "قایق",
        "traffic light" to "چراغ راهنمایی",
        "fire hydrant" to "شیر آتش‌نشانی",
        "stop sign" to "تابلو ایست",
        "parking meter" to "پارکومتر",
        "bench" to "نیمکت",
        "bird" to "پرنده",
        "cat" to "گربه",
        "dog" to "سگ",
        "horse" to "اسب",
        "sheep" to "گوسفند",
        "cow" to "گاو",
        "elephant" to "فیل",
        "bear" to "خرس",
        "zebra" to "گورخر",
        "giraffe" to "زرافه",
        "backpack" to "کوله‌پشتی",
        "umbrella" to "چتر",
        "handbag" to "کیف دستی",
        "tie" to "کراوات",
        "suitcase" to "چمدان",
        "frisbee" to "فریزبی",
        "skis" to "اسکی",
        "snowboard" to "اسنوبرد",
        "sports ball" to "توپ ورزشی",
        "kite" to "بادبادک",
        "baseball bat" to "چوب بیسبال",
        "baseball glove" to "دستکش بیسبال",
        "skateboard" to "اسکیتبورد",
        "surfboard" to "تخته موج‌سواری",
        "tennis racket" to "راکت تنیس",
        "bottle" to "بطری",
        "wine glass" to "جام شراب",
        "cup" to "فنجان",
        "fork" to "چنگال",
        "knife" to "چاقو",
        "spoon" to "قاشق",
        "bowl" to "کاسه",
        "banana" to "موز",
        "apple" to "سیب",
        "sandwich" to "ساندویچ",
        "orange" to "پرتقال",
        "broccoli" to "بروکلی",
        "carrot" to "هویج",
        "hot dog" to "هات‌داگ",
        "pizza" to "پیتزا",
        "donut" to "دونات",
        "cake" to "کیک",
        "chair" to "صندلی",
        "couch" to "مبل",
        "potted plant" to "گیاه گلدانی",
        "bed" to "تخت",
        "dining table" to "میز غذاخوری",
        "toilet" to "توالت",
        "tv" to "تلویزیون",
        "laptop" to "لپ‌تاپ",
        "mouse" to "ماوس",
        "remote" to "ریموت",
        "keyboard" to "صفحه‌کلید",
        "cell phone" to "تلفن همراه",
        "microwave" to "مایکروویو",
        "oven" to "فر",
        "toaster" to "توستر",
        "sink" to "سینک",
        "refrigerator" to "یخچال",
        "book" to "کتاب",
        "clock" to "ساعت",
        "vase" to "گلدان",
        "scissors" to "قیچی",
        "teddy bear" to "عروسک خرس",
        "hair drier" to "سشوار",
        "toothbrush" to "مسواک",

        // Common ML Kit Image Labeling concepts and synonyms
        "people" to PEOPLE,
        "human" to PEOPLE,
        "crowd" to "جمعیت",
        "portrait" to "پرتره",
        "selfie" to "سلفی",
        "face" to "چهره",
        "smile" to "لبخند",
        "food" to "غذا",
        "dish" to "غذا",
        "cuisine" to "غذا",
        "meal" to "غذا",
        "breakfast" to "صبحانه",
        "lunch" to "ناهار",
        "dinner" to "شام",
        "snack" to "میان‌وعده",
        "fast food" to "غذای سریع",
        "junk food" to "غذای سریع",
        "comfort food" to "غذا",
        "local food" to "غذا",
        "natural foods" to "غذا",
        "whole food" to "غذا",
        "recipe" to "غذا",
        "ingredient" to "مواد غذایی",
        "dessert" to "دسر",
        "baked goods" to "شیرینی",
        "pastry" to "شیرینی",
        "cookie" to "کلوچه",
        "biscuit" to "بیسکویت",
        "chocolate" to "شکلات",
        "ice cream" to "بستنی",
        "cupcake" to "کاپ‌کیک",
        "birthday cake" to "کیک تولد",
        "bread" to "نان",
        "cheese" to "پنیر",
        "egg" to "تخم‌مرغ",
        "hamburger" to "همبرگر",
        "pasta" to "پاستا",
        "rice" to "برنج",
        "soup" to "سوپ",
        "salad" to "سالاد",
        "seafood" to "غذای دریایی",
        "fish" to "ماهی",
        "meat" to "گوشت",
        "barbecue" to "کباب",
        "fruit" to "میوه",
        "watermelon" to "هندوانه",
        "pomegranate" to "انار",
        "melon" to "طالبی",
        "vegetable" to "سبزیجات",
        "produce" to "میوه و سبزیجات",
        "dairy" to "لبنیات",
        "drink" to "نوشیدنی",
        "beverage" to "نوشیدنی",
        "coffee" to "قهوه",
        "tea" to "چای",
        "juice" to "آبمیوه",
        "wine" to "شراب",
        "beer" to "آبجو",
        "tableware" to "ظروف",
        "plate" to "بشقاب",
        "mug" to "لیوان",
        "table" to "میز",
        "interior design" to INDOOR,
        "room" to "اتاق",
        "living room" to "اتاق نشیمن",
        "bedroom" to "اتاق خواب",
        "kitchen" to "آشپزخانه",
        "bathroom" to "حمام",
        "office" to "دفتر کار",
        "furniture" to "مبلمان",
        "sofa" to "مبل",
        "couch" to "مبل",
        "shelf" to "قفسه",
        "cabinet" to "کمد",
        "lamp" to "لامپ",
        "window" to "پنجره",
        "door" to "در",
        "nature" to NATURE,
        "natural landscape" to "چشم‌انداز",
        "landscape" to "چشم‌انداز",
        "mountain" to "کوه",
        "hill" to "تپه",
        "rock" to "سنگ",
        "tree" to "درخت",
        "plant" to "گیاه",
        "flower" to "گل",
        "grass" to "چمن",
        "forest" to "جنگل",
        "woodland" to "جنگل",
        "sky" to "آسمان",
        "cloud" to "ابر",
        "sunset" to "غروب",
        "sunrise" to "طلوع",
        "water" to "آب",
        "sea" to "دریا",
        "ocean" to "اقیانوس",
        "lake" to "دریاچه",
        "river" to "رود",
        "beach" to "ساحل",
        "coast" to "ساحل",
        "sand" to "ماسه",
        "island" to "جزیره",
        "snow" to "برف",
        "ice" to "یخ",
        "waterfall" to "آبشار",
        "winter" to "زمستان",
        "animal" to "حیوان",
        "mammal" to "پستاندار",
        "pet" to "حیوان خانگی",
        "wildlife" to "حیات‌وحش",
        "insect" to "حشره",
        "butterfly" to "پروانه",
        "duck" to "اردک",
        "chicken" to "مرغ",
        "city" to "شهر",
        "town" to "شهر",
        "urban area" to "شهر",
        "street" to "خیابان",
        "road" to "جاده",
        "building" to "ساختمان",
        "architecture" to "معماری",
        "house" to "خانه",
        "skyscraper" to "آسمان‌خراش",
        "bridge" to "پل",
        "church" to "کلیسا",
        "mosque" to "مسجد",
        "temple" to "معبد",
        "vehicle" to "وسیله نقلیه",
        "automobile" to "خودرو",
        "aircraft" to "هواپیما",
        "ship" to "کشتی",
        "clothing" to "پوشاک",
        "dress" to "لباس",
        "shirt" to "پیراهن",
        "jeans" to "شلوار جین",
        "shoe" to "کفش",
        "hat" to "کلاه",
        "bag" to "کیف",
        "watch" to "ساعت مچی",
        "glasses" to "عینک",
        "sunglasses" to "عینک آفتابی",
        "jewellery" to "جواهرات",
        "jewelry" to "جواهرات",
        "ring" to "انگشتر",
        "necklace" to "گردنبند",
        "sport" to SPORTS,
        "sports" to SPORTS,
        "ball" to "توپ",
        "football" to "فوتبال",
        "basketball" to "بسکتبال",
        "tennis" to "تنیس",
        "swimming" to "شنا",
        "cycling" to "دوچرخه‌سواری",
        "running" to "دویدن",
        "gym" to "باشگاه",
        "stadium" to "استادیوم",
        "music" to MUSIC,
        "musical instrument" to "ساز",
        "guitar" to "گیتار",
        "piano" to "پیانو",
        "violin" to "ویولن",
        "drum" to "طبل",
        "concert" to "کنسرت",
        "performance" to "اجرای موسیقی",
        "dance" to "رقص",
        "dancing" to "رقص",
        "party" to PARTY,
        "celebration" to "جشن",
        "festival" to "جشنواره",
        "event" to "رویداد",
        "wedding" to WEDDING,
        "wedding ceremony" to "مراسم عروسی",
        "wedding reception" to "مراسم عروسی",
        "bride" to "عروس",
        "groom" to "داماد",
        "wedding dress" to "لباس عروس",
        "wedding ring" to "حلقه ازدواج",
        "veil" to "تور عروس",
        "bouquet" to "دسته گل",
        "flower bouquet" to "دسته گل",
        "balloon" to "بادکنک",
        "candle" to "شمع",
        "gift" to "هدیه",
        "confetti" to "کاغذ رنگی",
        "birthday" to BIRTHDAY,
        "christmas" to CHRISTMAS,
        "christmas tree" to "درخت کریسمس",
        "christmas decoration" to "تزئینات کریسمس",
        "christmas ornament" to "تزئینات کریسمس",
        "santa claus" to "بابا نوئل",
        "halloween" to HALLOWEEN,
        "pumpkin" to "کدو تنبل",
        "jack-o'-lantern" to "کدو تنبل",
        "fireworks" to "آتش‌بازی",
        "yalda" to YALDA,
        "graduation" to GRADUATION,
        "graduation cap" to "کلاه فارغ‌التحصیلی",
        "diploma" to "مدرک",
        "art" to "هنر",
        "painting" to "نقاشی",
        "drawing" to "طراحی",
        "sculpture" to "مجسمه",
        "toy" to "اسباب‌بازی",
        "doll" to "عروسک",
        "puzzle" to "پازل",
        "game" to "بازی",
        "computer" to "رایانه",
        "telephone" to "تلفن",
        "mobile phone" to "تلفن همراه",
        "camera" to "دوربین",
        "television" to "تلویزیون",
        "paper" to "کاغذ",
        "document" to "سند",
        "money" to "پول",
        "coin" to "سکه",
        "banknote" to "اسکناس",
        "park" to "پارک",
        "garden" to "باغ",
        "farm" to "مزرعه",
        "fashion good" to CLOTHING,
        "fashion goods" to CLOTHING,
        "home good" to "لوازم خانه",
        "home goods" to "لوازم خانه",
        "place" to null,
        "places" to null,
        "plants" to "گیاه",
        "field" to "دشت",
        "sun" to "خورشید",
        "moon" to "ماه",
        "night" to "شب",
        "light" to "نور",
        "fire" to "آتش",
        "smoke" to "دود",
        "car" to "خودرو",
        "airport" to "فرودگاه",
        "restaurant" to "رستوران",
        "store" to "فروشگاه",
        "market" to "بازار",
        "library" to "کتابخانه",
        "school" to "مدرسه",
        "museum" to "موزه",
        "hospital" to "بیمارستان",
        "sports venue" to "ورزشگاه",
        "swimming pool" to "استخر",
        "monochrome" to "تک‌رنگ",
        "black and white" to "سیاه و سفید",
        "pattern" to "طرح",
        "texture" to "بافت",
        "design" to "طراحی",
        "poster" to "پوستر",
        "sign" to "تابلو",
        "map" to "نقشه",
        "diagram" to "نمودار",
        "photography" to null,
        "photo" to null,
        "picture" to null,
        "image" to null,
        "snapshot" to null,
        "stock photography" to null
    ).toMap()

    private data class CategoryRule(
        val label: String,
        val direct: Set<String>,
        val weak: Set<String> = emptySet(),
        val minimumWeak: Int = 2
    )

    private val CATEGORY_RULES = listOf(
        CategoryRule(
            label = FOOD,
            direct = setOf(
                "غذا", "دسر", "شیرینی", "کلوچه", "بیسکویت", "شکلات", "بستنی", "کیک", "کیک تولد",
                "کاپ‌کیک", "نان", "پنیر", "تخم‌مرغ", "پیتزا", "ساندویچ", "همبرگر", "هات‌داگ",
                "پاستا", "برنج", "سوپ", "سالاد", "غذای دریایی", "ماهی", "گوشت", "کباب", "میوه",
                "سبزیجات", "میوه و سبزیجات", "لبنیات", "نوشیدنی", "قهوه", "چای", "آبمیوه", "شراب",
                "آبجو", "موز", "سیب", "پرتقال", "بروکلی", "هویج", "دونات", "صبحانه", "ناهار", "شام",
                "میان‌وعده", "غذای سریع", "مواد غذایی", "هندوانه", "انار", "طالبی"
            ),
            weak = setOf(
                "ظروف", "بشقاب", "کاسه", "فنجان", "لیوان", "بطری", "جام شراب", "میز غذاخوری",
                "چنگال", "قاشق", "چاقو"
            )
        ),
        CategoryRule(
            label = NATURE,
            direct = setOf(
                NATURE, "چشم‌انداز", "کوه", "کوهستان", "تپه", "سنگ", "جنگل", "درخت", "گیاه", "گل",
                "چمن", "آسمان", "ابر", "غروب", "طلوع", "دریاچه", "رود", "آبشار", "برف", "یخ",
                "درخت", "دشت", "مزرعه", "باغ", "پارک", "حیات‌وحش", "خورشید", "ماه", "شب",
                "ساحل", "دریا", "اقیانوس", "ماسه", "جزیره"
            )
        ),
        CategoryRule(
            label = BEACH,
            direct = setOf("ساحل", "دریا", "اقیانوس", "ماسه", "جزیره", "قایق", "تخته موج‌سواری")
        ),
        CategoryRule(
            label = ANIMALS,
            direct = setOf(
                "حیوان", "حیوان خانگی", "پستاندار", "پرنده", "گربه", "سگ", "اسب", "گوسفند", "گاو",
                "فیل", "خرس", "گورخر", "زرافه", "ماهی", "حشره", "پروانه", "اردک", "مرغ", "حیات‌وحش"
            )
        ),
        CategoryRule(
            label = VEHICLES,
            direct = setOf(
                "وسیله نقلیه", "خودرو", "دوچرخه", "موتورسیکلت", "هواپیما", "هواپیما", "اتوبوس",
                "قطار", "کامیون", "قایق", "کشتی", "کشتی"
            )
        ),
        CategoryRule(
            label = CITY,
            direct = setOf(
                "شهر", "خیابان", "جاده", "ساختمان", "معماری", "خانه", "آسمان‌خراش", "پل", "کلیسا",
                "مسجد", "معبد", "فروشگاه", "بازار", "فرودگاه", "مدرسه", "موزه", "بیمارستان",
                "رستوران", "کتابخانه"
            )
        ),
        CategoryRule(
            label = INDOOR,
            direct = setOf(
                INDOOR, "اتاق", "اتاق نشیمن", "اتاق خواب", "آشپزخانه", "حمام", "دفتر کار", "مبلمان",
                "مبل", "تخت", "صندلی", "میز", "قفسه", "کمد", "لامپ", "پنجره", "در", "توالت",
                "تلویزیون", "یخچال", "فر", "مایکروویو", "سینک", "توستر", "لوازم خانه"
            )
        ),
        CategoryRule(
            label = SPORTS,
            direct = setOf(
                SPORTS, "توپ", "توپ ورزشی", "اسکی", "اسنوبرد", "اسکیتبورد", "تخته موج‌سواری",
                "راکت تنیس", "استادیوم", "باشگاه", "دویدن", "شنا", "فوتبال", "بسکتبال", "تنیس",
                "دوچرخه‌سواری", "ورزشگاه", "استخر", "فریزبی", "چوب بیسبال", "دستکش بیسبال"
            )
        ),
        CategoryRule(
            label = MUSIC,
            direct = setOf(MUSIC, "ساز", "گیتار", "پیانو", "ویولن", "طبل", "کنسرت", "اجرای موسیقی")
        ),
        CategoryRule(
            label = CLOTHING,
            direct = setOf(
                "پوشاک", "پوشاک و لوازم شخصی", "لباس", "پیراهن", "شلوار جین", "کفش", "کلاه", "کیف", "کیف دستی",
                "کوله‌پشتی", "چمدان", "کراوات", "عینک", "عینک آفتابی", "جواهرات", "انگشتر",
                "گردنبند", "ساعت مچی", "چتر", "کفش"
            )
        ),
        CategoryRule(
            label = ART,
            direct = setOf("هنر", "نقاشی", "طراحی", "مجسمه", "اسباب‌بازی", "عروسک", "پازل", "بازی", "کتاب")
        )
    )

    private val DROP_LABELS = setOf("عکاسی", "عکس", "تصویر")

    fun refine(
        imageLabels: List<Pair<String, Float>>,
        objectLabels: List<Pair<String, Float>>,
        faceCount: Int
    ): List<Pair<String, Float>> {
        val evidence = LinkedHashMap<String, Float>()

        fun collect(rawLabel: String, confidence: Float, fromObjectDetector: Boolean) {
            if (!confidence.isFinite()) return
            val value = confidence.coerceIn(0f, 1f)
            val key = normalizeKey(rawLabel) ?: return
            val mapped = LABEL_MAP.containsKey(key)
            val canonical = (
                if (mapped) {
                    LABEL_MAP[key]
                } else {
                    rawLabel.trim().take(MAX_LABEL_LENGTH)
                }
                ) ?: return
            if (canonical.isBlank() || canonical in DROP_LABELS) return
            val minimum = when {
                fromObjectDetector -> MIN_OBJECT_CONFIDENCE
                mapped -> MIN_IMAGE_CONFIDENCE
                else -> MIN_UNKNOWN_CONFIDENCE
            }
            if (value < minimum) return
            val previous = evidence[canonical]
            if (previous == null || value > previous) evidence[canonical] = value
        }

        imageLabels.forEach { (text, confidence) -> collect(text, confidence, fromObjectDetector = false) }
        objectLabels.forEach { (text, confidence) -> collect(text, confidence, fromObjectDetector = true) }

        val output = LinkedHashMap<String, Float>()
        evidence.entries
            .sortedByDescending { it.value }
            .take(MAX_SPECIFIC_LABELS)
            .forEach { output[it.key] = it.value }

        resolveCategories(evidence, faceCount).forEach { (label, confidence) ->
            val existing = output[label]
            if (existing == null || confidence > existing) output[label] = confidence
        }
        resolveOccasions(evidence).forEach { (label, confidence) ->
            val existing = output[label]
            if (existing == null || confidence > existing) output[label] = confidence
        }
        return output.map { it.key to it.value }
    }

    private fun resolveCategories(evidence: Map<String, Float>, faceCount: Int): List<Pair<String, Float>> {
        val results = mutableListOf<Pair<String, Float>>()
        if (faceCount > 0) {
            val peopleEvidence = evidence[PEOPLE] ?: evidence["جمعیت"] ?: evidence["پرتره"] ?: 0f
            results.add(PEOPLE to maxOf(0.86f, peopleEvidence))
        }
        CATEGORY_RULES.forEach { rule ->
            val directConfidence = rule.direct
                .mapNotNull { label -> evidence[label] }
                .maxOrNull() ?: 0f
            val weakCount = rule.weak.count { label ->
                (evidence[label] ?: 0f) >= MIN_CUE_CONFIDENCE
            }
            val score = when {
                directConfidence >= MIN_CATEGORY_CONFIDENCE -> directConfidence
                weakCount >= rule.minimumWeak -> (0.58f + 0.04f * weakCount).coerceAtMost(0.70f)
                else -> 0f
            }
            if (score >= MIN_CATEGORY_CONFIDENCE) {
                val existingIndex = results.indexOfFirst { it.first == rule.label }
                if (existingIndex >= 0) {
                    if (score > results[existingIndex].second) results[existingIndex] = rule.label to score
                } else {
                    results.add(rule.label to score)
                }
            }
        }
        return results.sortedByDescending { it.second }.take(MAX_CATEGORIES)
    }

    private fun resolveOccasions(evidence: Map<String, Float>): List<Pair<String, Float>> {
        fun confidenceOf(vararg labels: String): Float =
            labels.maxOfOrNull { evidence[it] ?: 0f } ?: 0f

        fun presentCount(labels: List<String>): Int =
            labels.count { (evidence[it] ?: 0f) >= MIN_CUE_CONFIDENCE }

        val occasions = mutableListOf<Pair<String, Float>>()

        val birthdayScore = run {
            val direct = confidenceOf(BIRTHDAY)
            val cake = confidenceOf("کیک تولد", "کیک", "کاپ‌کیک")
            val support = presentCount(
                listOf("شمع", "بادکنک", "کاغذ رنگی", "هدیه", PARTY, "جشن")
            )
            when {
                direct >= MIN_CUE_CONFIDENCE -> maxOf(direct, 0.86f)
                confidenceOf("کیک تولد") >= MIN_CUE_CONFIDENCE -> 0.86f
                cake >= 0.50f && support >= 1 -> (0.80f + 0.03f * support).coerceAtMost(0.90f)
                else -> 0f
            }
        }
        if (birthdayScore >= MIN_OCCASION_CONFIDENCE) occasions.add(BIRTHDAY to birthdayScore)

        val weddingScore = run {
            val direct = confidenceOf(WEDDING, "مراسم عروسی")
            val strongCues = listOf("عروس", "داماد", "لباس عروس", "حلقه ازدواج", "تور عروس")
            val strongCount = presentCount(strongCues)
            val support = presentCount(listOf("دسته گل", PARTY, "جشن"))
            when {
                direct >= MIN_CUE_CONFIDENCE -> maxOf(direct, 0.90f)
                strongCount >= 2 -> 0.86f + 0.03f * support
                confidenceOf("عروس", "داماد", "لباس عروس") >= 0.50f -> 0.79f + 0.03f * support
                else -> 0f
            }.coerceAtMost(0.95f)
        }
        if (weddingScore >= MIN_OCCASION_CONFIDENCE) occasions.add(WEDDING to weddingScore)

        val partyScore = run {
            val direct = confidenceOf(PARTY, "جشن")
            val strongCues = presentCount(
                listOf("بادکنک", "کاغذ رنگی", "رقص", "جمعیت", "بوفه", "جشنواره")
            )
            when {
                direct >= MIN_CUE_CONFIDENCE -> maxOf(direct, 0.84f)
                strongCues >= 2 && confidenceOf("میز غذاخوری") < 0.45f -> 0.76f + 0.03f * strongCues
                strongCues >= 2 && presentCount(listOf("بادکنک", "کاغذ رنگی", "رقص", "بوفه")) >= 1 ->
                    0.78f + 0.02f * strongCues
                else -> 0f
            }.coerceAtMost(0.90f)
        }
        if (partyScore >= MIN_OCCASION_CONFIDENCE) occasions.add(PARTY to partyScore)

        val christmasScore = run {
            val direct = confidenceOf(CHRISTMAS, "درخت کریسمس", "بابا نوئل")
            val cues = presentCount(listOf("درخت کریسمس", "بابا نوئل", "تزئینات کریسمس"))
            when {
                direct >= MIN_CUE_CONFIDENCE -> maxOf(direct, 0.88f)
                cues >= 2 -> 0.83f
                else -> 0f
            }
        }
        if (christmasScore >= MIN_OCCASION_CONFIDENCE) occasions.add(CHRISTMAS to christmasScore)

        val halloweenScore = run {
            val direct = confidenceOf(HALLOWEEN)
            when {
                direct >= MIN_CUE_CONFIDENCE -> maxOf(direct, 0.88f)
                confidenceOf("کدو تنبل") >= 0.50f && confidenceOf("ماسک", "لباس") >= MIN_CUE_CONFIDENCE ->
                    0.80f
                else -> 0f
            }
        }
        if (halloweenScore >= MIN_OCCASION_CONFIDENCE) occasions.add(HALLOWEEN to halloweenScore)

        val graduationScore = run {
            val direct = confidenceOf(GRADUATION, "مراسم فارغ‌التحصیلی")
            val cues = presentCount(listOf("کلاه فارغ‌التحصیلی", "مدرک"))
            when {
                direct >= MIN_CUE_CONFIDENCE -> maxOf(direct, 0.86f)
                cues >= 2 -> 0.82f
                else -> 0f
            }
        }
        if (graduationScore >= MIN_OCCASION_CONFIDENCE) {
            occasions.add(GRADUATION to graduationScore)
        }

        val yaldaScore = run {
            val direct = confidenceOf(YALDA)
            val hasWatermelon = confidenceOf("هندوانه") >= MIN_CUE_CONFIDENCE
            val hasPomegranate = confidenceOf("انار") >= MIN_CUE_CONFIDENCE
            when {
                direct >= MIN_CUE_CONFIDENCE -> maxOf(direct, 0.86f)
                hasWatermelon && hasPomegranate -> 0.80f
                else -> 0f
            }
        }
        if (yaldaScore >= MIN_OCCASION_CONFIDENCE) occasions.add(YALDA to yaldaScore)

        return occasions.sortedByDescending { it.second }.take(MAX_OCCASIONS)
    }

    private fun normalizeKey(rawLabel: String): String? {
        val trimmed = rawLabel.trim()
        if (trimmed.isEmpty()) return null
        return trimmed.lowercase(Locale.ROOT)
            .replace(WHITESPACE, " ")
    }

    private val WHITESPACE = Regex("\\s+")
}
