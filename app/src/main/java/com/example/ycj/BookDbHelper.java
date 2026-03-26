package com.example.ycj;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据库助手：管理图书数据，包括添加和查找。
 * 映射空间位置到书架编号。
 */
public class BookDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "books.db";
    private static final int DATABASE_VERSION = 8; // Updated for Book Covers

    public static final String TABLE_BOOKS = "books";
    public static final String COLUMN_ID = "_id";
    public static final String COLUMN_TITLE = "title";
    public static final String COLUMN_AUTHOR = "author";
    public static final String COLUMN_ISBN = "isbn";
    public static final String COLUMN_SHELF_ID = "shelf_id"; // 书架编号，如 "1_A", "2_B"
    public static final String COLUMN_COVER_RES_ID = "cover_res_id"; // 封面资源ID

    public static final String TABLE_USERS = "users";
    public static final String COLUMN_USERNAME = "username";
    public static final String COLUMN_PASSWORD_HASH = "password_hash";
    public static final String COLUMN_SALT = "salt";
    public static final String COLUMN_ROLE = "role"; // 0: User, 1: Admin

    private static final String TABLE_CREATE =
            "CREATE TABLE " + TABLE_BOOKS + " (" +
                    COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    COLUMN_TITLE + " TEXT, " +
                    COLUMN_AUTHOR + " TEXT, " +
                    COLUMN_ISBN + " TEXT, " +
                    COLUMN_SHELF_ID + " TEXT, " +
                    COLUMN_COVER_RES_ID + " INTEGER" +
                    ")";

    private static final String TABLE_USERS_CREATE =
            "CREATE TABLE " + TABLE_USERS + " (" +
                    COLUMN_USERNAME + " TEXT PRIMARY KEY, " +
                    COLUMN_PASSWORD_HASH + " TEXT, " +
                    COLUMN_SALT + " TEXT, " +
                    COLUMN_ROLE + " INTEGER" +
                    ")";

    public BookDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(TABLE_CREATE);
        db.execSQL(TABLE_USERS_CREATE);
        // 预填充数据
        prepopulateBooks(db);
        // 预置默认管理员
        prepopulateAdmin(db);
    }

    private void prepopulateAdmin(SQLiteDatabase db) {
        try {
            String salt = com.example.ycj.SecurityUtils.generateSalt();
            String hash = com.example.ycj.SecurityUtils.hashPassword("Admin@123", salt);
            ContentValues values = new ContentValues();
            values.put(COLUMN_USERNAME, "admin");
            values.put(COLUMN_PASSWORD_HASH, hash);
            values.put(COLUMN_SALT, salt);
            values.put(COLUMN_ROLE, 1); // Admin
            db.insert(TABLE_USERS, null, values);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 7) {
             db.execSQL(TABLE_USERS_CREATE);
             prepopulateAdmin(db);
        } else {
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_BOOKS);
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_USERS);
            onCreate(db);
        }
    }

    private void prepopulateBooks(SQLiteDatabase db) {
        // Floor 1 - A (Fiction/Novels) - 左上角
        insertBook(db, new Book("红楼梦", "曹雪芹", "9787020002207", "1_A", R.drawable.cover_1));
        insertBook(db, new Book("百年孤独", "加西亚·马尔克斯", "9787544253994", "1_A", R.drawable.cover_2));
        insertBook(db, new Book("活着", "余华", "9787506365437", "1_A", R.drawable.cover_3));
        insertBook(db, new Book("西游记", "吴承恩", "9787020002202", "1_A", R.drawable.cover_4));
        insertBook(db, new Book("三国演义", "罗贯中", "9787020002203", "1_A", R.drawable.cover_5));
        insertBook(db, new Book("水浒传", "施耐庵", "9787020002204", "1_A", R.drawable.cover_1));
        insertBook(db, new Book("追风筝的人", "卡勒德·胡赛尼", "9787208061644", "1_A", R.drawable.cover_2));
        insertBook(db, new Book("解忧杂货店", "东野圭吾", "9787544270878", "1_A", R.drawable.cover_3));

        // Floor 1 - B (History/Humanities) - 右上角
        insertBook(db, new Book("万历十五年", "黄仁宇", "9787108009821", "1_B", R.drawable.cover_4));
        insertBook(db, new Book("明朝那些事儿", "当年明月", "9787505722460", "1_B", R.drawable.cover_5));
        insertBook(db, new Book("史记", "司马迁", "9787101003048", "1_B", R.drawable.cover_1));
        insertBook(db, new Book("人类简史", "尤瓦尔·赫拉利", "9787508647357", "1_B", R.drawable.cover_2));
        insertBook(db, new Book("全球通史", "斯塔夫里阿诺斯", "9787301204689", "1_B", R.drawable.cover_3));
        insertBook(db, new Book("中国通史", "吕思勉", "9787550215757", "1_B", R.drawable.cover_4));
        insertBook(db, new Book("大秦帝国", "孙皓晖", "9787508620220", "1_B", R.drawable.cover_5));

        // Floor 1 - C (Lifestyle/Cooking) - 左下角
        insertBook(db, new Book("极简主义生活", "Joshua Becker", "9787508678900", "1_C", R.drawable.cover_1));
        insertBook(db, new Book("做饭的艺术", "Julia Child", "9787508647586", "1_C", R.drawable.cover_2));
        insertBook(db, new Book("断舍离", "山下英子", "9787540467332", "1_C", R.drawable.cover_3));
        insertBook(db, new Book("下厨房", "下厨房", "9787508642239", "1_C", R.drawable.cover_4));
        insertBook(db, new Book("贝太厨房", "贝太", "9787508642230", "1_C", R.drawable.cover_5));

        // Floor 1 - D (Children/Comics) - 右下角
        insertBook(db, new Book("小王子", "圣埃克苏佩里", "9787020108305", "1_D", R.drawable.cover_1));
        insertBook(db, new Book("父与子", "埃·奥·卜劳恩", "9787544324311", "1_D", R.drawable.cover_2));
        insertBook(db, new Book("哈利波特与魔法石", "J.K.罗琳", "9787020002207", "1_D", R.drawable.cover_3));
        insertBook(db, new Book("夏洛的网", "E·B·怀特", "9787020002207", "1_D", R.drawable.cover_4));
        insertBook(db, new Book("海贼王", "尾田荣一郎", "9787534023903", "1_D", R.drawable.cover_5));
        insertBook(db, new Book("火影忍者", "��本齐史", "9787505623903", "1_D", R.drawable.cover_1));
        insertBook(db, new Book("哆啦A梦", "藤子·F·不二雄", "9787538612341", "1_D", R.drawable.cover_2));

        // === Floor 2 Precise Shelves ===

        // Horizontal Shelves (Top) - Design & Art
        // h_shelf_01 (10.8m - 16.8m)
        insertBook(db, new Book("设计心理学", "Donald Norman", "9787508618685", "h_shelf_01", R.drawable.cover_3));
        insertBook(db, new Book("写给大家看的设计书", "Robin Williams", "9787115170286", "h_shelf_01", R.drawable.cover_4));

        // h_shelf_02 (18.8m - 24.8m)
        insertBook(db, new Book("艺术的故事", "贡布里希", "9787547702802", "h_shelf_02", R.drawable.cover_5));
        insertBook(db, new Book("点石成金", "Steve Krug", "9787111165159", "h_shelf_02", R.drawable.cover_1));

        // h_shelf_03 (26.8m - 32.8m)
        insertBook(db, new Book("平面设计中的网格系统", "Josef Muller-Brockmann", "9787532298642", "h_shelf_03", R.drawable.cover_2));

        // Vertical Shelves (Bottom) - Distributed Categories

        // CS / Java / Android (Left Side: v01 - v04)
        insertBook(db, new Book("Java编程思想", "Bruce Eckel", "978yr847586", "v_shelf_01", R.drawable.cover_3));
        insertBook(db, new Book("Effective Java", "Joshua Bloch", "9787111029871", "v_shelf_01", R.drawable.cover_4));
        insertBook(db, new Book("深入理解Java虚拟机", "周志明", "9787111421900", "v_shelf_02", R.drawable.cover_5));
        insertBook(db, new Book("Android开发艺术探索", "任玉刚", "9787121269391", "v_shelf_03", R.drawable.cover_1));
        insertBook(db, new Book("第一行代码", "郭霖", "9787115373557", "v_shelf_04", R.drawable.cover_2));

        // General Computing (v05 - v06)
        insertBook(db, new Book("算法导论", "Cormen", "9787111407010", "v_shelf_05", R.drawable.cover_3));
        insertBook(db, new Book("计算机网络", "谢希仁", "9787121201633", "v_shelf_06", R.drawable.cover_4));

        // Python / AI (v08 - v10) (Skipping v07 short)
        insertBook(db, new Book("Python编程：从入门到实践", "Eric Matthes", "9787115428028", "v_shelf_08", R.drawable.cover_5));
        insertBook(db, new Book("流畅的Python", "Ramalho", "9787115454157", "v_shelf_09", R.drawable.cover_1));
        insertBook(db, new Book("机器学习", "周志华", "9787302423287", "v_shelf_10", R.drawable.cover_2));
        insertBook(db, new Book("深度学习", "Ian Goodfellow", "9787115461476", "v_shelf_10", R.drawable.cover_3));

        // Science / SciFi (v11 - v12)
        insertBook(db, new Book("人工智能", "李开复", "9787560066191", "v_shelf_11", R.drawable.cover_4));
        insertBook(db, new Book("三体", "刘慈欣", "9787536692930", "v_shelf_12", R.drawable.cover_5));
        insertBook(db, new Book("时间简史", "Stephen Hawking", "9787535732309", "v_shelf_12", R.drawable.cover_1));
        insertBook(db, new Book("物种起源", "Charles Darwin", "9787544622325", "v_shelf_12", R.drawable.cover_2));
    }

    // Internal helper for prepopulation
    private void insertBook(SQLiteDatabase db, Book book) {
        ContentValues values = new ContentValues();
        values.put(COLUMN_TITLE, book.getTitle());
        values.put(COLUMN_AUTHOR, book.getAuthor());
        values.put(COLUMN_ISBN, book.getIsbn());
        values.put(COLUMN_SHELF_ID, book.getShelfId());
        values.put(COLUMN_COVER_RES_ID, book.getCoverResId());
        db.insert(TABLE_BOOKS, null, values);
    }

    // Public method to search books
    public List<Book> searchBooks(String query) {
        List<Book> books = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();

        String selection = COLUMN_TITLE + " LIKE ?";
        String[] selectionArgs = new String[]{"%" + query + "%"};

        Cursor cursor = db.query(TABLE_BOOKS, null, selection, selectionArgs, null, null, null);
        try {
            if (cursor.moveToFirst()) {
                do {
                    int idIdx = cursor.getColumnIndex(COLUMN_ID);
                    int titleIdx = cursor.getColumnIndex(COLUMN_TITLE);
                    int authorIdx = cursor.getColumnIndex(COLUMN_AUTHOR);
                    int isbnIdx = cursor.getColumnIndex(COLUMN_ISBN);
                    int shelfIdx = cursor.getColumnIndex(COLUMN_SHELF_ID);
                    int coverIdx = cursor.getColumnIndex(COLUMN_COVER_RES_ID);

                    if (idIdx >= 0 && titleIdx >= 0 && authorIdx >= 0 && isbnIdx >= 0 && shelfIdx >= 0 && coverIdx >= 0) {
                        Book book = new Book(
                                cursor.getString(titleIdx),
                                cursor.getString(authorIdx),
                                cursor.getString(isbnIdx),
                                cursor.getString(shelfIdx),
                                cursor.getInt(coverIdx)
                        );
                        book.setId(cursor.getInt(idIdx));
                        books.add(book);
                    }
                } while (cursor.moveToNext());
            }
        } finally {
            cursor.close();
            db.close();
        }

        return books;
    }

    // 注册新用户
    public boolean registerUser(String username, String password, int role) {
        SQLiteDatabase db = this.getWritableDatabase();

        // Check if user exists
        Cursor cursor = db.query(TABLE_USERS, new String[]{COLUMN_USERNAME},
                COLUMN_USERNAME + "=?", new String[]{username}, null, null, null);
        if (cursor != null && cursor.getCount() > 0) {
            cursor.close();
            return false; // Username taken
        }

        String salt = com.example.ycj.SecurityUtils.generateSalt();
        String hash = com.example.ycj.SecurityUtils.hashPassword(password, salt);

        ContentValues values = new ContentValues();
        values.put(COLUMN_USERNAME, username);
        values.put(COLUMN_PASSWORD_HASH, hash);
        values.put(COLUMN_SALT, salt);
        values.put(COLUMN_ROLE, role);

        long result = db.insert(TABLE_USERS, null, values);
        return result != -1;
    }

    // 验证登录
    public int checkLogin(String username, String password) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.query(TABLE_USERS, new String[]{COLUMN_PASSWORD_HASH, COLUMN_SALT, COLUMN_ROLE},
                COLUMN_USERNAME + "=?", new String[]{username}, null, null, null);

        if (cursor != null && cursor.moveToFirst()) {
            String storedHash = cursor.getString(0);
            String salt = cursor.getString(1);
            int role = cursor.getInt(2);
            cursor.close();

            String checkHash = com.example.ycj.SecurityUtils.hashPassword(password, salt);
            if (storedHash.equals(checkHash)) {
                return role; // Return role (0 or 1)
            }
        } else {
             if (cursor != null) cursor.close();
        }
        return -1; // Login failed
    }
}
