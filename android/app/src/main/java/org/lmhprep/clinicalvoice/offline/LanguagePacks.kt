package org.lmhprep.clinicalvoice.offline

/**
 * Offline multi-language clinical packs for Ethiopia's major languages.
 * Prototype reference summaries based on WHO community health protocols;
 * MUST be reviewed by licensed clinicians/HEW trainers before clinical use.
 */
object LanguagePacks {

    data class Pack(
        val code: String,
        val shortLabel: String,
        val displayName: String,
        val urgentPrefix: String,
        val outOfScope: String,
        val notFound: String,
        val summaries: Map<String, String>,
    )

    val supported: List<Pack> = listOf(
        Pack(
            code = "en",
            shortLabel = "EN",
            displayName = "English",
            urgentPrefix = LocalSafetyGuard.URGENT_PREFIX_EN,
            outOfScope = LocalSafetyGuard.OUT_OF_SCOPE_MESSAGE,
            notFound = "No matching local guideline section found. Consult a supervisor or refer if unsure.",
            summaries = emptyMap(), // Uses bundled assets/guidelines/*.md
        ),
        Pack(
            code = "am",
            shortLabel = "አማ",
            displayName = "አማርኛ (Amharic)",
            urgentPrefix = "አስቸኳይ ማስጠንቀቂያ፡ የአደጋ ምልክት ተገኝቷል። ታካሚውን ወዲያውኑ ወደ ጤና ጣቢያ ወይም ሆስፒታል ይላኩ።",
            outOfScope = "ከወሰን ውጭ፡ ይህ የጤና ድጋፍ መሳሪያ የእናቶች (ANC/PNC)፣ የሕፃናት (IMCI) እና ተላላፊ ያልሆኑ በሽታዎች (ደም ግፊት፣ ስኳር፣ ስትሮክ) መመሪያ ጥያቄዎችን ብቻ ይመልሳል።",
            notFound = "ተዛማጅ የመመሪያ ክፍል አልተገኘም። እርግጠኛ ካልሆኑ ተቆጣጣሪ ያማክሩ ወይም ወደ ጤና ጣቢያ ይላኩ።",
            summaries = mapOf(
                "IMCI-1" to "አጠቃላይ የሕፃናት አደጋ ምልክቶች፡ መጠጣት/መጥባት አለመቻል፣ ሁሉንም ማስታወክ፣ መንቀጥቀጥ ወይም በጣም መድከም/ራስ መሳት ካለ እንደ ከባድ በሽታ መድበው ወዲያውኑ ወደ ጤና ጣቢያ ወይም ሆስፒታል ይላኩ።",
                "IMCI-2" to "ሳል ወይም የመተንፈስ ችግር፡ ሕፃኑ ተረጋግቶ እያለ የትንፋሽ ፍጥነትን ለ1 ሙሉ ደቂቃ ይቁጠሩ። ከ2–12 ወር >= 50 ትንፋሽ/ደቂቃ፣ ከ12 ወር–5 ዓመት >= 40 ትንፋሽ/ደቂቃ ፈጣን ትንፋሽ ነው። የደረት መግባት፣ ስትራይደር ወይም አደጋ ምልክት ካለ የመጀመሪያውን አንቲባዮቲክ ሰጥተው ወዲያውኑ ይላኩ። ያለ አደጋ ምልክት ፈጣን ትንፋሽ ካለ በአፍ አሞክሲሲሊን ሰጥተው በ2–3 ቀን ይከታተሉ።",
                "IMCI-3" to "ተቅማጥ እና የውሃ እጥረት፡ ከባድ የውሃ እጥረት (መድከም፣ የገቡ ዓይኖች፣ መጠጣት አለመቻል፣ የቆዳ መመለስ >= 2 ሰከንድ) ካለ ORS እየሰጡ ወዲያውኑ ይላኩ። መጠነኛ እጥረት ካለ ለ4 ሰዓት ORS እና ዚንክ (10–20 mg/ቀን ለ10–14 ቀን) ይስጡ፤ መመገብና ጡት ማጥባትን ይቀጥሉ።",
                "ANC-1" to "መደበኛ የቅድመ ወሊድ ክትትል (ANC)፡ ቢያንስ 8 ጉብኝቶች ይመከራሉ። በእያንዳንዱ ጉብኝት የደም ግፊት፣ ክብደት፣ የፅንስ እንቅስቃሴ/ልብ ምት (>= 20 ሳምንት)፣ የደም ማነስ እና አደጋ ምልክቶችን ያረጋግጡ። በየቀኑ ብረት (30–60 mg) እና ፎሊክ አሲድ (400 mcg) ይስጡ።",
                "ANC-2" to "የእርግዝና አደጋ ምልክቶች፡ ከባድ ራስ ምታት፣ የእይታ ብዥታ፣ የሆድ ላይ ህመም፣ መንቀጥቀጥ፣ የማህፀን ደም መፍሰስ፣ ከፍተኛ ትኩሳት (> 38.0°C)፣ የፅንስ እንቅስቃሴ መቀነስ፣ ወይም ከፍተኛ ደም ግፊት (>= 140/90፣ በተለይ >= 160/110) ካለ ወዲያውኑ ወደ ጤና ጣቢያ ወይም ሆስፒታል ይላኩ።",
                "ANC-3" to "የድህረ ወሊድ ክትትል (PNC)፡ እናትና አዲስ የተወለደ ሕፃንን በ24 ሰዓት፣ 3ኛ ቀን፣ 7ኛ ቀን እና 6 ሳምንት ይገምግሙ። በእናቲቱ ላይ ከባድ ደም መፍሰስ (> 1 ፓድ/ሰዓት)፣ ትኩሳት ወይም ከባድ ራስ ምታት፣ በሕፃኑ ላይ መጥባት አለመቻል፣ መንቀጥቀጥ፣ ፈጣን ትንፋሽ (>= 60/ደቂቃ) ወይም ትኩሳት (>= 37.5°C) ካለ ወዲያውኑ ይላኩ።",
                "NCD-1" to "የደም ግፊት ምርመራ፡ ታካሚው ለ5 ደቂቃ ካረፈ በኋላ 2 ጊዜ ይለኩ። መደበኛ < 120/80 mmHg ነው። >= 140/90 ከሆነ በሌላ ቀን ይድገሙ ወይም ለማረጋገጫ ይላኩ። >= 180/120 mmHg ወይም ከደረት ህመም/ትንፋሽ ማጠር ጋር >= 140/90 ከሆነ በእለቱ ወዲያውኑ ወደ ጤና ጣቢያ/ሆስፒታል ይላኩ።",
                "NCD-2" to "የስኳር ሕመም አደጋ ምልክቶች፡ ደም ስኳር < 70 mg/dL ሆኖ ታካሚው ንቁ ከሆነ 15 g ስኳር (በውሃ የተበጠበጠ) ሰጥተው በ15 ደቂቃ ይድገሙ። ራስን መሳት፣ ማስታወክ፣ ጥልቅ ፈጣን ትንፋሽ ወይም የፍራፍሬ ሽታ ያለው ትንፋሽ (DKA) ካለ ምንም ፈሳሽ በአፍ ሳይሰጡ ወዲያውኑ ይላኩ።",
                "NCD-3" to "ድንገተኛ ስትሮክ (FAST)፡ የፊት መዛባት (F)፣ የእጅ ድክመት (A) ወይም የንግግር መዘላለፍ (S) ካለ የሕክምና አደጋ ነው (T)። ምልክቶቹ የጀመሩበትን ሰዓት መዝግበው ምግብ፣ ውሃ ወይም አስፕሪን ሳይሰጡ ወዲያውኑ ወደ ሆስፒታል ይላኩ።",
            ),
        ),
        Pack(
            code = "om",
            shortLabel = "OM",
            displayName = "Afaan Oromoo",
            urgentPrefix = "AKEEKACHISA HATATTAMAA: Mallattoon balaa argameera. Dhukkubsataa battalumatti gara buufata fayyaa ykn hospitaalaa dhihoo ergaa.",
            outOfScope = "Daangaa ala: Meeshaan kun gaaffiiwwan qajeelfama fayyaa haadholii (ANC/PNC), daa'immanii (IMCI) fi dhukkuboota daddarboo hin taane (dhiibbaa dhiigaa, sukkaara, istirookii) qofa deebisa.",
            notFound = "Qajeelfamni walfakkaatu hin argamne. Yoo shakkite supərvaayizara gaafadhu ykn gara buufata fayyaa ergi.",
            summaries = mapOf(
                "IMCI-1" to "Mallattoolee balaa daa'immanii: dhuguu/hodhuu dadhabuu, hunda ol deebisuu, gaggabuu ykn baay'ee dadhabuu/of wallaaluu yoo jiraate dhibee cimaa jedhanii battalumatti ergaa.",
                "IMCI-2" to "Qufaa ykn rakkina hargansuu: daa'imni yeroo tasgabbaa'u daqiiqaa 1 guutuu lakkaa'aa. Ji'a 2–12 >= 50/daq, ji'a 12–waggaa 5 >= 40/daq hargansuu ariifataadha. Qomni gara keessatti harkifamuu ykn mallattoon balaa yoo jiraate antobaayootikii jalqabaa kennanii hatattamaan ergaa.",
                "IMCI-3" to "Baasaa fi hanqina bishaanii: hanqinni bishaanii cimaan yoo jiraate ORS kennitutti hatattamaan ergaa. Hanqina giddu-galeessaaf sa'aatii 4 ORS fi ziinkii (10–20 mg/guyyaa guyyaa 10–14) kennaa.",
                "ANC-1" to "Hordoffii ulfaa (ANC): yoo xiqqaate qunnamtii 8 gorsama. Dhiibbaa dhiigaa, ulfaatina, sochii/dhahannaa onnee daa'imaa (>= torban 20), hir'ina dhiigaa fi mallattoolee balaa ilaalaa; ayiranii fi foolik asiidii guyyaa guyyaan kennaa.",
                "ANC-2" to "Mallattoolee balaa ulfaa: dhukkubbii mataa cimaa, ijaan sirriitti arguu dadhabuu, dhukkubbii garaa cimaa, gaggabuu, dhiigni bahuu, ho'a qaamaa (> 38.0°C), ykn dhiibbaa dhiigaa >= 140/90 (keessattuu >= 160/110) yoo jiraate battalumatti ergaa.",
                "ANC-3" to "Hordoffii da'umsa boodaa (PNC): haadha fi daa'ima sa'aatii 24, guyyaa 3, guyyaa 7 fi torban 6tti ilaalaa. Dhiigni cimaan, ho'i qaamaa ykn daa'imni hodhuu dadhabuun/hargansuu ariifataan (>= 60/daq) yoo jiraate hatattamaan ergaa.",
                "NCD-1" to "Dhiibbaa dhiigaa: daqiiqaa 5 boqochiisanii al 2 safaraa. Normal < 120/80 mmHg. >= 140/90 guyyaa biraa irra deebi'aa. >= 180/120 ykn mallattoo dhukkubbii qomaa/hargansuu waliin >= 140/90 yoo ta'e guyyaadhuma sana hatattamaan ergaa.",
                "NCD-2" to "Dhukkuba sukkaaraa: sukkaara dhiigaa < 70 mg/dL fi dhukkubsataan dammaqaa yoo ta'e sukkaara 15 g kennaa daqiiqaa 15tti ilaalaa. Yoo of wallaale ykn mallattoon DKA jiraate bishaan osoo hin kennin hatattamaan ergaa.",
                "NCD-3" to "Istirookii hatattamaa (FAST): fuulli jal'achuu (F), harki dadhabuu (A), haasaa rakkisaa (S) balaa cimaadha (T). Yeroo itti jalqabe galmeessanii nyaata, bishaan ykn aspiiriin osoo hin kennin battalumatti hospitaalaa ergaa.",
            ),
        ),
        Pack(
            code = "ti",
            shortLabel = "TI",
            displayName = "ትግርኛ (Tigrigna)",
            urgentPrefix = "ህጹጽ መጠንቀቕታ፡ ምልክት ሓደጋ ተረኺቡ ኣሎ። ነቲ ሕሙም ብቕልጡፍ ናብ ቀረባ ማእከል ጥዕና ወይ ሆስፒታል ስደድዎ።",
            outOfScope = "ካብ ደረት ወጻኢ፡ እዚ መሳርሒ ሕቶታት መምርሒ ጥዕና ኣዴታት (ANC/PNC)፣ ህጻናት (IMCI)፣ ከምኡ'ውን ጸቕጢ ደም፣ ሽኮር፣ ስትሮክ ጥራይ ይምልስ።",
            notFound = "ዝመሳሰል መምርሒ ኣይተረኽበን። ርግጸኛ እንተዘይኮንኩም ተቖጻጻሪ ኣማኽሩ ወይ ናብ ማእከል ጥዕና ስደዱ።",
            summaries = mapOf(
                "IMCI-1" to "ሓፈሻዊ ምልክታት ሓደጋ ህጻናት፡ ምስታይ/ምጥባው ዘይምኽኣል፣ ኩሉ ምምላስ፣ ምንቅጥቃጥ ወይ ኣዝዩ ምድካም እንተሃልዩ ብቕልጡፍ ናብ ሆስፒታል ስደዱ።",
                "IMCI-2" to "ሰዓል ወይ ጸገም ምስትንፋስ፡ ቆልዓ ሃዲኡ እንከሎ ፍጥነት ትንፋስ ን1 ደቒቕ ቁጸሩ። 2–12 ወርሒ >= 50/ደቒቕ፣ 12 ወርሒ–5 ዓመት >= 40/ደቒቕ ቅልጡፍ ትንፋስ እዩ። ምልክት ሓደጋ እንተሃልዩ ቀዳማይ ኣንቲባዮቲክ ሂብኩም ህጹጽ ስደዱ።",
                "IMCI-3" to "ውጽኣትን ሕጽረት ማይን፡ ከቢድ ሕጽረት ማይ እንተሃልዩ ORS እናሃብኩም ብቕልጡፍ ስደዱ። ማእከላይ ሕጽረት እንተሃልዩ ን4 ሰዓት ORSን ዚንክን (10–20 mg/መዓልቲ ን10–14 መዓልቲ) ሃቡ።",
                "ANC-1" to "ስሩዕ ክትትል ጥንሲ (ANC)፡ ብውሕዱ 8 ምብጻሕ ይምከር። ጸቕጢ ደም፣ ክብደት፣ ምንቅስቓስ ድቂ (>= 20 ሰሙን)ን ምልክታት ሓደጋን ፈትሹ፤ ሓጺንን ፎሊክ ኣሲድን ሃቡ።",
                "ANC-2" to "ምልክታት ሓደጋ ጥንሲ፡ ከቢድ ሕማም ርእሲ፣ ምርኣይ ምጽጋም፣ ከቢድ ሕማም ከብዲ፣ ምንቅጥቃጥ፣ ምፍሳስ ደም፣ ልዑል ረስኒ (> 38.0°C) ወይ ጸቕጢ ደም >= 140/90 (>= 160/110) እንተሃልዩ ብቕልጡፍ ስደዱ።",
                "ANC-3" to "ክትትል ድሕሪ ሕርሲ (PNC)፡ ኣደን ሓድሽ ሕጻንን ኣብ 24 ሰዓት፣ 3ይ መዓልቲ፣ 7ይ መዓልትን 6 ሰሙንን ፈትሹ። ምልክት ሓደጋ እንተሃልዩ ብቕልጡፍ ስደዱ።",
                "NCD-1" to "ጸቕጢ ደም፡ ድሕሪ 5 ደቒቕ ዕረፍቲ 2 ግዜ ለክዑ። መደበኛ < 120/80 mmHg። >= 180/120 mmHg ወይ ምስ ቃንዛ ኣፍልቢ/ሕጽረት ትንፋስ >= 140/90 እንተኾይኑ ህጹጽ ስደዱ።",
                "NCD-2" to "ሕማም ሽኮር፡ ሽኮር ደም < 70 mg/dL ኮይኑ ሕሙም ንቑሕ እንተኾይኑ 15 g ሽኮር ሃቡ። ውኖ እንተኣጥፊኡ ወይ ምልክት DKA እንተሃልዩ ብኣፍ ፈሳሲ ከይሃብኩም ብቕልጡፍ ስደዱ።",
                "NCD-3" to "ሃንደበታዊ ስትሮክ (FAST)፡ ገጽ ምጥዋይ (F)፣ ድኽመት ኢድ (A)፣ ጸገም ዘረባ (S) ህጹጽ ሓደጋ እዩ (T)። ግዜ ምጅማር መዝጊብኩም ምግቢ፣ ማይ ወይ ኣስፕሪን ከይሃብኩም ናብ ሆስፒታል ስደዱ።",
            ),
        ),
        Pack(
            code = "so",
            shortLabel = "SO",
            displayName = "Soomaali",
            urgentPrefix = "DIGNIIN DEGDEG AH: Calaamad khatar ah ayaa la helay. Bukaan-socodka isla markiiba u gudbi xarunta caafimaadka ama isbitaalka kuugu dhow.",
            outOfScope = "Ka baxsan baaxadda: Qalabkani wuxuu ka jawaabaa oo keliya su'aalaha hagista caafimaadka hooyada (ANC/PNC), carruurta (IMCI), iyo cudurrada aan la kala qaadin (dhiigkar, sonkorow, istaroog).",
            notFound = "Qayb hage ah oo ku habboon lama helin. Haddii aad ka shakisan tahay la tasho kormeeraha ama u gudbi xarunta caafimaadka.",
            summaries = mapOf(
                "IMCI-1" to "Calaamadaha khatarta carruurta: cabbi/nuugi kari la'aan, matag joogto ah, gariir, ama daal daran/miir beelid — isla markiiba u gudbi isbitaal.",
                "IMCI-2" to "Qufac ama neef-qabatin: tirso neefsashada 1 daqiiqo oo buuxda. 2–12 bilood >= 50/daq, 12 bilood–5 sano >= 40/daq waa neef degdeg ah. Haddii calaamad khatar ahi jirto sii antibiyootigga koowaad isla markaana u gudbi.",
                "IMCI-3" to "Shuban iyo fuuqbax: fuuqbax daran u gudbi degdeg adigoo ORS siinaya. Fuuqbax dhexdhexaad ah sii ORS 4 saac iyo zinc (10–20 mg/maalintii 10–14 maalmood).",
                "ANC-1" to "Daryeelka uurka (ANC): ugu yaraan 8 booqasho ayaa lagula taliyaa. Cabbiir dhiig-karka, miisaanka, dhaqdhaqaaqa uurjiifka (>= 20 toddobaad), dhiig-yarida, iyo sii iron/folic acid maalin kasta.",
                "ANC-2" to "Calaamadaha khatarta uurka: madax-xanuun daran, aragti isku darsanta, xanuun calool daran, gariir, dhiig-bax, qandho sare (> 38.0°C), ama dhiig-kar >= 140/90 (gaar ahaan >= 160/110) — u gudbi degdeg.",
                "ANC-3" to "Daryeelka dhalmada ka dib (PNC): qiimee hooyada iyo ilmaha 24 saac, maalinta 3, 7, iyo 6 toddobaad. Calaamad khatar ah isla markiiba u gudbi.",
                "NCD-1" to "Dhiig-kar: cabbiir 2 jeer ka dib 5 daqiiqo nasasho. Caadi < 120/80 mmHg. >= 180/120 ama >= 140/90 oo wata xabad-xanuun/neef-qabatin u gudbi degdeg isla maalintaas.",
                "NCD-2" to "Sonkorow: sonkorta dhiigga < 70 mg/dL haddii bukaanku miir qabo sii 15 g sonkor oo dib u hubi 15 daqiiqo. Haddii uu miir beelay ama DKA jiro waxba afka ha ka siin ee u gudbi degdeg.",
                "NCD-3" to "Istaroog degdeg ah (FAST): waji qaloocan (F), gacan tabar daran (A), hadal culus (S) waa xaalad degdeg ah (T). Qor waqtiga uu bilaabmay, ha siin cunto/biyo/asbiriin, u gudbi isbitaal degdeg.",
            ),
        ),
    )

    private val byCode = supported.associateBy { it.code }

    fun get(code: String): Pack = byCode[code] ?: supported.first()
}
