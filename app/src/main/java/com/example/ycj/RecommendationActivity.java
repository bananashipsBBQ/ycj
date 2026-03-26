package com.example.ycj;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.annotation.NonNull;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * 图书智能推荐功能页面
 * 1. 猜你喜欢：基于协同过滤算法（模拟）
 * 2. 人脸导购：基于人脸属性分析（模拟）
 */
public class RecommendationActivity extends AppCompatActivity {

    private ScrollView personalizedContainer;
    private ScrollView faceContainer;
    private LinearLayout personalizedList;
    private LinearLayout faceRecoList;
    private TextView tvAnalysisResult;
    private ImageView ivFacePreview;
    private Uri photoUri;

    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    openCamera();
                } else {
                    Toast.makeText(this, "需要相机权限才能拍照", Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<Uri> takePictureLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (success) {
                    ivFacePreview.setImageURI(photoUri);
                    startFaceAnalysis();
                }
            });

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    ivFacePreview.setImageURI(uri);
                    startFaceAnalysis();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recommendation);

        NavigationManager.initialize(getApplicationContext());
        // Views
        RadioGroup modeSelector = findViewById(R.id.mode_selector);
        personalizedContainer = findViewById(R.id.personalized_container);
        faceContainer = findViewById(R.id.face_container);
        personalizedList = findViewById(R.id.personalized_list);
        faceRecoList = findViewById(R.id.face_reco_list);
        tvAnalysisResult = findViewById(R.id.tv_analysis_result);
        ivFacePreview = findViewById(R.id.iv_face_preview);
        Button btnTakePhoto = findViewById(R.id.btn_take_photo);

        // Mode Switching
        modeSelector.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_personalized) {
                personalizedContainer.setVisibility(View.VISIBLE);
                faceContainer.setVisibility(View.GONE);
            } else {
                personalizedContainer.setVisibility(View.GONE);
                faceContainer.setVisibility(View.VISIBLE);
            }
        });

        // Load content
        loadPersonalizedRecommendations();

        // Face Analysis Button
        btnTakePhoto.setOnClickListener(v -> showImageSourceDialog());
    }

    private void showImageSourceDialog() {
        String[] options = {"拍照", "从相册选择"};
        new AlertDialog.Builder(this)
                .setTitle("选择图片来源")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        checkCameraPermission();
                    } else {
                        try {
                            pickImageLauncher.launch("image/*");
                        } catch (Exception e) {
                            Toast.makeText(this, "无法打开相册: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .show();
    }

    private void checkCameraPermission() {
        // Android 6.0+ 需要动态权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                openCamera();
            } else {
                requestPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
        } else {
            openCamera();
        }
    }

    private void openCamera() {
        try {
            File photoFile = createImageFile();
            // 必须使用 FileProvider 在 Android 7.0+ 上共享文件
            photoUri = FileProvider.getUriForFile(this,
                    getApplicationContext().getPackageName() + ".fileprovider",
                    photoFile);
            takePictureLauncher.launch(photoUri);
        } catch (IOException ex) {
            Toast.makeText(this, "创建图片文件失败", Toast.LENGTH_SHORT).show();
            ex.printStackTrace();
        } catch (android.content.ActivityNotFoundException ex) {
            Toast.makeText(this, "未找到相机应用，可能是模拟器未配置摄像头", Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            Toast.makeText(this, "相机启动错误: " + ex.getMessage(), Toast.LENGTH_SHORT).show();
            ex.printStackTrace();
        }
    }

    private File createImageFile() throws IOException {
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String imageFileName = "JPEG_" + timeStamp + "_";
        File storageDir = getExternalFilesDir(null);
        return File.createTempFile(imageFileName, ".jpg", storageDir);
    }

    private void startFaceAnalysis() {
        tvAnalysisResult.setText("正在分析人脸特征...");
        faceRecoList.removeAllViews();

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
             // Mock Analysis Result
            String[] genders = {"男", "女"};
            // 细化年龄段，每组跨度不超过5岁
            String[] ages = {
                    "8-12岁 (小学生)",
                    "13-17岁 (中学生)",
                    "18-22岁 (大学生)",
                    "23-27岁 (职场新人)",
                    "28-32岁 (职场晋升)",
                    "33-37岁 (中层管理)",
                    "38-42岁 (资深专家)",
                    "43-47岁 (高层管理)",
                    "48-52岁 (事业巅峰)",
                    "53-57岁 (临近退休)",
                    "58岁以上 (退休生活)"
            };

            Random random = new Random();
            String gender = genders[random.nextInt(genders.length)];
            String age = ages[random.nextInt(ages.length)];

            String analysisText = "检测结果: " + gender + ", " + age;
            tvAnalysisResult.setText(analysisText);

            loadFaceRecommendations(gender, age);

        }, 1500);
    }

    private void loadPersonalizedRecommendations() {
        personalizedList.removeAllViews();

        // Header
        addSectionHeader(personalizedList, "基于您的浏览历史 (历史类)");
        // Update locations using NavigationManager
        NavigationManager nav = NavigationManager.getInstance();

        addBookItem(personalizedList, "大明王朝1566", "张宏杰", "历史/小说", nav.getLocationDescription("1_B"));
        addBookItem(personalizedList, "万历十五年", "黄仁宇", "历史", nav.getLocationDescription("1_B"));

        // Header
        addSectionHeader(personalizedList, "基于购买记录 (编程类)");
        addBookItem(personalizedList, "Effective Java", "Joshua Bloch", "计算机/Java", nav.getLocationDescription("v_shelf_01"));
        addBookItem(personalizedList, "Android 编程权威指南", "Bill Phillips", "计算机/Android", nav.getLocationDescription("v_shelf_03"));

        // Header
        addSectionHeader(personalizedList, "猜你喜欢 (协同过滤推荐)");
        addBookItem(personalizedList, "设计模式之禅", "秦小波", "计算机/设计", nav.getLocationDescription("h_shelf_01"));
        addBookItem(personalizedList, "明朝那些事儿", "当年明月", "历史", nav.getLocationDescription("1_B"));
    }

    private void loadFaceRecommendations(String gender, String age) {
        faceRecoList.removeAllViews();
        addSectionHeader(faceRecoList, "为您所在的群体推荐 (" + gender + ", " + age.split(" ")[0] + "):");

        NavigationManager nav = NavigationManager.getInstance();

        if (age.contains("小学生")) { // 8-12
            addBookItem(faceRecoList, "哈利波特全集", "J.K.罗琳", "少儿/魔幻", nav.getLocationDescription("1_D"));
            addBookItem(faceRecoList, "十万个为什么", "科普", "少儿/科普", nav.getLocationDescription("1_D"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "丁丁历险记", "埃尔热", "漫画", nav.getLocationDescription("1_D"));
                addBookItem(faceRecoList, "海底两万里", "凡尔纳", "科幻", nav.getLocationDescription("1_D"));
            } else {
                addBookItem(faceRecoList, "小王子", "圣埃克苏佩里", "文学", nav.getLocationDescription("1_D"));
                addBookItem(faceRecoList, "长袜子皮皮", "林格伦", "童话", nav.getLocationDescription("1_D"));
            }
        } else if (age.contains("中学生")) { // 13-17
            addBookItem(faceRecoList, "三体", "刘慈欣", "科幻", nav.getLocationDescription("v_shelf_12"));
            addBookItem(faceRecoList, "高中知识清单", "学霸笔记", "教育", nav.getLocationDescription("1_C"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "明朝那些事儿", "当年明月", "历史", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "福尔摩斯探案集", "柯南·道尔", "侦探", nav.getLocationDescription("1_A"));
            } else {
                addBookItem(faceRecoList, "苏菲的世界", "乔斯坦·贾德", "哲学/小说", nav.getLocationDescription("1_A"));
                addBookItem(faceRecoList, "红楼梦", "曹雪芹", "经典文学", nav.getLocationDescription("1_A"));
            }
        } else if (age.contains("大学生")) { // 18-22
            addBookItem(faceRecoList, "考研英语词汇", "新东方", "教育", nav.getLocationDescription("1_C"));
            addBookItem(faceRecoList, "批判性思维", "摩尔", "思维", nav.getLocationDescription("1_B"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "黑客与画家", "Paul Graham", "计算机", nav.getLocationDescription("v_shelf_05"));
                addBookItem(faceRecoList, "人性的弱点", "卡耐基", "励志", nav.getLocationDescription("1_C"));
            } else {
                addBookItem(faceRecoList, "看见", "柴静", "传记/纪实", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "我们仨", "杨绛", "文学", nav.getLocationDescription("1_A"));
            }
        } else if (age.contains("职场新人")) { // 23-27
            addBookItem(faceRecoList, "非暴力沟通", "马歇尔", "心理学", nav.getLocationDescription("1_B"));
            addBookItem(faceRecoList, "金字塔原理", "巴巴拉·明托", "方法论", nav.getLocationDescription("1_C"));
             if (gender.equals("男")) {
                addBookItem(faceRecoList, "代码大全", "Steve McConnell", "计算机", nav.getLocationDescription("v_shelf_02"));
                addBookItem(faceRecoList, "富爸爸穷爸爸", "清崎", "理财", nav.getLocationDescription("v_shelf_11"));
            } else {
                addBookItem(faceRecoList, "向前一步 (Lean In)", "谢丽尔·桑德伯格", "职场", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "断舍离", "山下英子", "生活", nav.getLocationDescription("1_C"));
            }
        } else if (age.contains("职场晋升")) { // 28-32
            addBookItem(faceRecoList, "高效能人士的七个习惯", "史蒂芬·柯维", "管理", nav.getLocationDescription("1_B"));
            addBookItem(faceRecoList, "原则", "瑞·达利欧", "思维", nav.getLocationDescription("1_B"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "从0到1", "彼得·蒂尔", "创业", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "卓有成效的管理者", "德鲁克", "管理", nav.getLocationDescription("1_B"));
            } else {
                addBookItem(faceRecoList, "这才是心理学", "斯坦诺维奇", "心理学", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "被讨厌的勇气", "岸见一郎", "心理学", nav.getLocationDescription("1_C"));
            }
        } else if (age.contains("中层管理")) { // 33-37
            addBookItem(faceRecoList, "影响力", "罗伯特·西奥迪尼", "心理学", nav.getLocationDescription("1_B"));
            addBookItem(faceRecoList, "正面管教", "简·尼尔森", "育儿", nav.getLocationDescription("1_C"));
            if (gender.equals("男")) {
               addBookItem(faceRecoList, "商业模式新生代", "奥斯特瓦德", "商业", nav.getLocationDescription("1_B"));
               addBookItem(faceRecoList, "激荡三十年", "吴晓波", "经济", nav.getLocationDescription("1_B"));
            } else {
               addBookItem(faceRecoList, "第二性", "波伏娃", "女性主义", nav.getLocationDescription("1_A"));
               addBookItem(faceRecoList, "父母效能训练", "托马斯·戈登", "育儿", nav.getLocationDescription("1_C"));
            }
        } else if (age.contains("资深专家")) { // 38-42
            addBookItem(faceRecoList, "穷查理宝典", "查理·芒格", "投资", nav.getLocationDescription("1_B"));
             addBookItem(faceRecoList, "思考，快与慢", "丹尼尔·卡尼曼", "心理学", nav.getLocationDescription("1_B"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "曾国藩传", "张宏杰", "传记", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "万历十五年", "黄仁宇", "历史", nav.getLocationDescription("1_B"));
            } else {
                addBookItem(faceRecoList, "成为 (Becoming)", "米歇尔·奥巴马", "传记", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "局外人", "加缪", "文学", nav.getLocationDescription("1_A"));
            }
        } else if (age.contains("高层管理")) { // 43-47
            addBookItem(faceRecoList, "基业长青", "柯林斯", "管理", nav.getLocationDescription("1_B"));
            addBookItem(faceRecoList, "乌合之众", "勒庞", "社会学", nav.getLocationDescription("1_B"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "孙子兵法", "孙武", "经典", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "变革的基因", "纳德拉", "商业", nav.getLocationDescription("1_B"));
            } else {
                addBookItem(faceRecoList, "邓小平时代", "傅高义", "传记", nav.getLocationDescription("1_B"));
addBookItem(faceRecoList, "书法有法", "孙晓云", "艺术", nav.getLocationDescription("h_shelf_03"));
            }
        } else if (age.contains("事业巅峰")) { // 48-52
            addBookItem(faceRecoList, "资治通鉴", "司马光", "历史", nav.getLocationDescription("1_B"));
            addBookItem(faceRecoList, "文明的冲突", "亨廷顿", "政治", nav.getLocationDescription("1_B"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "毛泽东选集", "毛泽东", "经典", nav.getLocationDescription("1_B"));
                addBookItem(faceRecoList, "国富论", "亚当·斯密", "经济", nav.getLocationDescription("1_B"));
            } else {
                addBookItem(faceRecoList, "百年孤独", "马尔克斯", "文学", nav.getLocationDescription("1_A"));
                addBookItem(faceRecoList, "美的历程", "李泽厚", "美学", nav.getLocationDescription("h_shelf_02"));
            }
        } else if (age.contains("临近退休")) { // 53-57
            addBookItem(faceRecoList, "黄帝内经", "佚名", "养生", nav.getLocationDescription("1_C"));
            addBookItem(faceRecoList, "人类简史", "尤瓦尔·赫拉利", "科普", nav.getLocationDescription("1_B"));
             if (gender.equals("男")) {
                addBookItem(faceRecoList, "大秦帝国", "孙皓晖", "历史小说", nav.getLocationDescription("1_A"));
                addBookItem(faceRecoList, "中国哲学简史", "冯友兰", "哲学", nav.getLocationDescription("1_B"));
            } else {
                addBookItem(faceRecoList, "生活蒙太奇", "天然", "绘本", nav.getLocationDescription("1_C"));
                addBookItem(faceRecoList, "瓦尔登湖", "梭罗", "文学", nav.getLocationDescription("1_A"));
            }
        } else { // 退休生活 (58+)
            addBookItem(faceRecoList, "本草纲目", "李时珍", "医学", nav.getLocationDescription("1_C"));
            addBookItem(faceRecoList, "唐诗三百首", "蘅塘退士", "诗词", nav.getLocationDescription("1_A"));
            if (gender.equals("男")) {
                addBookItem(faceRecoList, "三国演义", "罗贯中", "经典", nav.getLocationDescription("1_A"));
                addBookItem(faceRecoList, "书法有法", "孙晓云", "艺术", nav.getLocationDescription("h_shelf_03"));
            } else {
                addBookItem(faceRecoList, "窗边的小豆豆", "黑柳彻子", "回忆", nav.getLocationDescription("1_C"));
                addBookItem(faceRecoList, "种花手册", "园艺专家", "生活", nav.getLocationDescription("1_C"));
            }
        }
    }

    // Helper to add views dynamically
    private void addSectionHeader(LinearLayout container, String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(18);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(8, 32, 8, 12);
        // Use library primary color for section headers
        tv.setTextColor(ContextCompat.getColor(this, R.color.library_primary_dark));
        container.addView(tv);
    }

    private void addBookItem(LinearLayout container, String title, String author, String category, String specificLocation) {
        View itemView = getLayoutInflater().inflate(R.layout.item_book_recommendation, container, false);

        TextView tvTitle = itemView.findViewById(R.id.item_title);
        TextView tvInfo = itemView.findViewById(R.id.item_author_category);
        TextView tvLocation = itemView.findViewById(R.id.item_location);

        tvTitle.setText(title);
        tvInfo.setText(author + "  |  " + category);
        tvLocation.setText(specificLocation);

        // Add click listener to navigate to graph? (Optional, maybe later)
        itemView.setOnClickListener(v -> {
            Toast.makeText(this, "已为您在 " + specificLocation + " 找到《" + title + "》", Toast.LENGTH_SHORT).show();
            // In a real app, you might pass this book back to the Map activity
        });

        container.addView(itemView);
    }
}
