package com.example.ycj;

/**
 * 实体类：图书信息
 * 包含书名、作者、ISBN 以及在书店中的空间位置（书架编号）
 */
public class Book {
    private int id;
    private String title;
    private String author;
    private String isbn;
    private String shelfId; // 书架编号，如 "1_A" 表示一楼A区书架
    private int coverResId; // 封面图片资源ID

    public Book() {
    }

    public Book(String title, String author, String isbn, String shelfId, int coverResId) {
        this.title = title;
        this.author = author;
        this.isbn = isbn;
        this.shelfId = shelfId;
        this.coverResId = coverResId;
    }

    // Maintain constructor compatibility for existing code
    public Book(String title, String author, String isbn, String shelfId) {
        this(title, author, isbn, shelfId, R.drawable.cover_1); // Default cover
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthor() {
        return author;
    }

    public String getIsbn() {
        return isbn;
    }

    public String getShelfId() {
        return shelfId;
    }

    public int getCoverResId() {
        return coverResId;
    }

    public void setCoverResId(int coverResId) {
        this.coverResId = coverResId;
    }
}
