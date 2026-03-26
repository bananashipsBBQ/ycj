package com.example.ycj;

import android.Manifest;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 图书信息查询功能页面
 * 支持：关键字搜索、模拟封面扫描
 */
public class QueryActivity extends AppCompatActivity {

    private EditText etSearchQuery;
    private ScrollView resultContainer;
    private TextView tvTitle, tvAuthor, tvDesc, tvLocation;
    private ImageView ivCover;
    private BookDbHelper bookDbHelper;
    private Uri photoUri;
    private TextRecognizer textRecognizer;
    private boolean isScanSearch = false;

    // Gallery Picker Launcher
    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    photoUri = uri;
                    ivCover.setImageURI(photoUri);
                    ivCover.setVisibility(View.VISIBLE);
                    recognizeTextFromCover();
                }
            });

    // 权限请求 Launcher
    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    openCamera();
                } else {
                    Toast.makeText(this, "需要相机权限才能扫描图书封面", Toast.LENGTH_SHORT).show();
                }
            });

    // 拍照 Launcher
    private final ActivityResultLauncher<Uri> takePictureLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (success) {
                    if (photoUri != null) {
                        ivCover.setImageURI(photoUri);
                        ivCover.setVisibility(View.VISIBLE);
                        // 识别封面文字
                        recognizeTextFromCover();
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_query);

        NavigationManager.initialize(getApplicationContext());
        try {
            bookDbHelper = new BookDbHelper(this);
        } catch (Exception e) {
            Toast.makeText(this, "Wait, database initialization failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            e.printStackTrace();
        }

        // Initialize views
        etSearchQuery = findViewById(R.id.et_search_query);
        Button btnSearch = findViewById(R.id.btn_search);
        Button btnScan = findViewById(R.id.btn_scan_cover);
        resultContainer = findViewById(R.id.result_container);

        tvTitle = findViewById(R.id.tv_book_title);
        tvAuthor = findViewById(R.id.tv_book_author);
        tvDesc = findViewById(R.id.tv_book_desc);
        tvLocation = findViewById(R.id.tv_book_location);
        ivCover = findViewById(R.id.iv_book_cover);

        btnSearch.setOnClickListener(v -> {
            String q = etSearchQuery.getText().toString().trim();
            if (!q.isEmpty()) {
                isScanSearch = false; // Reset scan flag for text search
                performSearch(q);
            }
        });

        btnScan.setOnClickListener(v -> showImageSourceDialog());
    }

    private void showImageSourceDialog() {
        String[] options = {"拍照", "从相册选择"};
        new android.app.AlertDialog.Builder(this)
                .setTitle("选择图片来源")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        checkCameraPermission();
                    } else {
                        pickImageLauncher.launch("image/*");
                    }
                })
                .show();
    }

    private void checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera();
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void openCamera() {
        try {
            File photoFile = createImageFile();
            photoUri = FileProvider.getUriForFile(this,
                    getApplicationContext().getPackageName() + ".fileprovider",
                    photoFile);
            takePictureLauncher.launch(photoUri);
        } catch (IOException ex) {
            Toast.makeText(this, "创建临时文件失败", Toast.LENGTH_SHORT).show();
            // ex.printStackTrace(); // Optional logging
        } catch (Exception ex) {
            Toast.makeText(this, "相机无法启动: " + ex.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private File createImageFile() throws IOException {
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String imageFileName = "BOOK_" + timeStamp + "_";
        File storageDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        return File.createTempFile(imageFileName, ".jpg", storageDir);
    }

    private void performSearch(String query) {
        resultContainer.setVisibility(View.VISIBLE);

        List<Book> books = bookDbHelper.searchBooks(query);
        if (books.isEmpty()) {
            showBook(query, "未知作者", "未找到匹配图书，请尝试书名、作者或更短关键词。", "未找到位置", 0);
            return;
        }

        Book book = books.get(0);
        String shelfId = book.getShelfId();
        int floor = NavigationManager.getInstance().getFloorFromShelfCode(shelfId);

        String desc = "数据库命中 " + books.size() + " 条，当前显示最匹配的一本。";

        // Enhance location description
        String loc = formatLocation(floor, shelfId);

        showBook(book.getTitle(), book.getAuthor(), desc, loc, book.getCoverResId());
    }



    private String formatLocation(int floor, String shelfId) {
        String baseDesc = NavigationManager.getInstance().getLocationDescription(shelfId);
        if (baseDesc.equals(shelfId)) {
             return floor + "楼, 书架: " + shelfId;
        }
        return baseDesc;
    }

    private void recognizeTextFromCover() {
        if (photoUri == null) return;

        // Lazy initialization with error handling
        if (textRecognizer == null) {
            try {
                textRecognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            } catch (Exception e) {
                Toast.makeText(this, "OCR 初始化失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                e.printStackTrace();
                return;
            }
        }

        isScanSearch = true; // Set flag for scan search

        try {
            InputImage image = InputImage.fromFilePath(this, photoUri);
            Toast.makeText(this, "正在识别封面文字...", Toast.LENGTH_SHORT).show();

            textRecognizer.process(image)
                    .addOnSuccessListener(visionText -> {
                        processDetectedText(visionText);
                    })
                    .addOnFailureListener(e -> {
                        Toast.makeText(this, "识别失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
        } catch (IOException e) {
            Toast.makeText(this, "无法读取图片: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void processDetectedText(Text visionText) {
        String fullText = visionText.getText();
        if (fullText.isEmpty()) {
            Toast.makeText(this, "未检测到文字", Toast.LENGTH_SHORT).show();
            return;
        }

        // Strategy: Try searching for each line. If a match is found, stop.
        // If no match found for any line, search for the whole text or keywords.
        boolean found = false;

        // 1. Try to find exact matches from lines (e.g. "Effective Java")
        for (Text.TextBlock block : visionText.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                String lineText = line.getText().trim();
                if (lineText.length() > 1) {
                    List<Book> books = bookDbHelper.searchBooks(lineText);
                    if (!books.isEmpty()) {
                        performSearch(lineText);
                        found = true;
                        break;
                    }
                }
            }
            if (found) break;
        }

        if (!found) {
            // 2. Fallback: Search for the longest detected word/line to match something
             // Or just show the first detected meaningful text
            String firstLine = "";
            if (!visionText.getTextBlocks().isEmpty() && !visionText.getTextBlocks().get(0).getLines().isEmpty()) {
                firstLine = visionText.getTextBlocks().get(0).getLines().get(0).getText();
            }

            if (!firstLine.isEmpty()) {
                 Toast.makeText(this, "未精准匹配，尝试搜索: " + firstLine, Toast.LENGTH_SHORT).show();
                 performSearch(firstLine);
            } else {
                 Toast.makeText(this, "未能识别出有效的书名", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showBook(String title, String author, String desc, String loc, int coverResId) {
        tvTitle.setText(title);
        tvAuthor.setText(author);
        tvDesc.setText(desc);
        tvLocation.setText(loc);

        // Always prioritize the database cover ("real cover") over the scanned photo for the result view
        // to ensure consistent and high-quality display. Scanned photo is just the input method.
        if (coverResId != 0) {
            ivCover.setImageResource(coverResId);
            ivCover.setVisibility(View.VISIBLE);
        } else if (isScanSearch && photoUri != null) {
            // Fallback to scan if no DB cover exists (should not happen based on DB Init)
            ivCover.setImageURI(photoUri);
            ivCover.setVisibility(View.VISIBLE);
        } else {
            ivCover.setImageResource(R.drawable.bg_library_button); // Use a placeholder if available or hide
            // ivCover.setVisibility(View.GONE);
        }
    }
}
