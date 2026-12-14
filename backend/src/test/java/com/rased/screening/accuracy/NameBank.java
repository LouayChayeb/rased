package com.rased.screening.accuracy;

import java.util.List;

/**
 * Hand-written table of common Arabic names with the Latin spellings people really use: French
 * style (Maghreb), English style (Gulf, Levant, Egypt) and plain transliteration. Used only to
 * generate the synthetic labelled set; no real person is described.
 */
final class NameBank {

    private NameBank() {}

    /** One name: Arabic script, then Latin spellings (the first is the most common). */
    record Name(String arabic, List<String> latin) {
        Name(String arabic, String... latin) {
            this(arabic, List.of(latin));
        }
    }

    static final List<Name> MALE = List.of(
            new Name("محمد", "Mohamed", "Muhammad", "Mohammed", "Mohamad", "Mhamed"),
            new Name("أحمد", "Ahmed", "Ahmad", "Ahmet"),
            new Name("علي", "Ali", "Aly"),
            new Name("عمر", "Omar", "Umar", "Omer"),
            new Name("يوسف", "Youssef", "Yusuf", "Yousef", "Youcef"),
            new Name("خالد", "Khaled", "Khalid"),
            new Name("حسن", "Hassan", "Hasan"),
            new Name("حسين", "Hussein", "Hussain", "Houcine", "Hossein"),
            new Name("إبراهيم", "Ibrahim", "Brahim", "Ebrahim"),
            new Name("مصطفى", "Mustafa", "Moustapha", "Mostafa", "Mustapha"),
            new Name("سعيد", "Said", "Saeed", "Saied"),
            new Name("كريم", "Karim", "Kareem"),
            new Name("طارق", "Tarek", "Tariq", "Tarik"),
            new Name("جمال", "Jamal", "Djamel", "Jamel"),
            new Name("صالح", "Salah", "Saleh", "Salih"),
            new Name("هشام", "Hichem", "Hisham", "Hicham"),
            new Name("وليد", "Walid", "Waleed"),
            new Name("منصور", "Mansour", "Mansur"),
            new Name("ناصر", "Nasser", "Naser", "Nacer"),
            new Name("سليمان", "Slimane", "Suleiman", "Sulaiman"),
            new Name("رشيد", "Rachid", "Rashid", "Rachied"),
            new Name("عادل", "Adel", "Adil"),
            new Name("أمين", "Amine", "Amin"),
            new Name("حمزة", "Hamza", "Hamzah"),
            new Name("بلال", "Bilal", "Belal"),
            new Name("إسماعيل", "Ismail", "Smail", "Ismael"),
            new Name("محمود", "Mahmoud", "Mahmud"),
            new Name("سامي", "Sami", "Samy"),
            new Name("فيصل", "Faisal", "Fayçal", "Faycal"),
            new Name("زياد", "Ziad", "Ziyad"));

    static final List<Name> FEMALE = List.of(
            new Name("فاطمة", "Fatma", "Fatima", "Fatimah"),
            new Name("عائشة", "Aicha", "Aisha", "Aysha"),
            new Name("مريم", "Meriem", "Maryam", "Mariem"),
            new Name("زينب", "Zeineb", "Zainab", "Zaynab"),
            new Name("ليلى", "Leila", "Layla", "Leyla"),
            new Name("سلمى", "Salma", "Selma"),
            new Name("نور", "Nour", "Noor", "Nur"),
            new Name("أسماء", "Asma", "Asmaa"),
            new Name("خديجة", "Khadija", "Khadidja", "Khadijah"),
            new Name("هند", "Hind", "Hend"));

    /** Compound male names ("servant of ..."). */
    static final List<Name> COMPOUND_MALE = List.of(
            new Name("عبد الله", "Abdallah", "Abdullah", "Abdellah", "Abd Allah"),
            new Name("عبد الرحمن", "Abderrahmane", "Abdulrahman", "Abdelrahman", "Abd al-Rahman"),
            new Name("عبد القادر", "Abdelkader", "Abdulqader", "Abd el Kader"),
            new Name("عبد العزيز", "Abdelaziz", "Abdulaziz", "Abd al-Aziz"),
            new Name("نور الدين", "Noureddine", "Nour Eddine", "Nur al-Din"));

    static final List<Name> FAMILY = List.of(
            new Name("الهاشمي", "Al-Hashimi", "El Hachemi", "Hashemi"),
            new Name("الطرابلسي", "Trabelsi", "Al-Tarabulsi", "Ettrabelsi"),
            new Name("الشمري", "Al-Shammari", "Shammari", "Al Chammari"),
            new Name("القحطاني", "Al-Qahtani", "Qahtani", "Kahtani"),
            new Name("المصري", "El Masri", "Al-Masri", "Masri"),
            new Name("الزهراني", "Al-Zahrani", "Zahrani"),
            new Name("العتيبي", "Al-Otaibi", "Otaibi", "Al-Utaybi"),
            new Name("الدوسري", "Al-Dosari", "Dosari", "Al-Dossary"),
            new Name("الغامدي", "Al-Ghamdi", "Ghamdi"),
            new Name("الجبالي", "Jebali", "Al-Jabali", "Djebali"),
            new Name("العبيدي", "Labidi", "Al-Obaidi", "Obeidi"),
            new Name("الحمدي", "Hamdi", "Al-Hamdi"),
            new Name("الشريف", "Cherif", "Al-Sharif", "Sharif"),
            new Name("الخوري", "Khoury", "El Khoury", "Khouri"),
            new Name("المزغني", "Mezghani", "Al-Mazghani", "Mezghanni"),
            new Name("الغربي", "Gharbi", "Al-Gharbi", "Ghorbi"),
            new Name("السعيدي", "Saidi", "Al-Saidi", "Essaidi"),
            new Name("الزين", "Zine", "Al-Zein", "Ezzine"),
            new Name("بوزيد", "Bouzid", "Abu Zaid", "Bouzaid"),
            new Name("بن عمار", "Ben Ammar", "Bin Ammar", "Benammar"),
            new Name("بن يوسف", "Ben Youssef", "Bin Yusuf", "Benyoucef"),
            new Name("الكعبي", "Al-Kaabi", "Kaabi", "Al Kaabi"),
            new Name("المنصوري", "Al-Mansouri", "Mansouri", "El Mansouri"),
            new Name("النعيمي", "Al-Nuaimi", "Nouaimi", "Naimi"),
            new Name("البلوشي", "Al-Balushi", "Balouchi", "Baloushi"));
}
