
package com.zipmaster.pro;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import androidx.documentfile.provider.DocumentFile;
import java.io.*;
import java.util.*;
import java.util.zip.*;

public class MainActivity extends Activity {

    private static final int PICK_FILES = 10;
    private static final int CREATE_ZIP = 11;
    private static final int PICK_ZIP = 12;
    private static final int PICK_DEST = 13;

    private ArrayList<Uri> selected = new ArrayList<>();
    private Uri archiveUri;
    private TextView status, count, fileList;
    private LinearLayout root;

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF101827);
        getWindow().setNavigationBarColor(0xFF0B1220);
        buildUI();
    }

    private TextView label(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(8, 12, 8, 12);
        return t;
    }

    private Button btn(String s, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void buildUI() {
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(1);
        root.setPadding(20, 25, 20, 25);
        root.setBackgroundColor(0xFF0B1220);
        scroll.addView(root);
        setContentView(scroll);

        TextView title = label("📦 ZIP MASTER PRO", 25, 0xFFFFFFFF);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        root.addView(label("مدير الملفات وضغط الأرشيفات", 15, 0xFF28D69A));

        root.addView(btn("＋ إنشاء ZIP", this::pickFiles));
        root.addView(btn("📂 استخراج ZIP", this::pickZip));
        root.addView(btn("مسح الملفات", () -> {
            selected.clear();
            refresh();
            message("تم مسح الاختيار");
        }));

        count = label("الملفات: 0", 15, 0xFF28D69A);
        root.addView(count);

        fileList = label("لم يتم اختيار ملفات", 13, 0xFFFFFFFF);
        root.addView(fileList);

        status = label("جاهز للعمل", 14, 0xFF28D69A);
        root.addView(status);

        root.addView(label(
            "ZIP MASTER PRO • Version 1.0",
            12, 0xFF8294AA
        ));
    }

    private void message(String s) {
        status.setText(s);
    }

    private String nameOf(Uri uri) {
        String n = uri.getLastPathSegment();
        if (n == null) return "file";
        int i = n.lastIndexOf(':');
        return i >= 0 ? n.substring(i + 1) : n;
    }

    private void refresh() {
        count.setText("الملفات: " + selected.size());

        StringBuilder s = new StringBuilder();
        for (Uri u : selected) {
            s.append("📄 ").append(nameOf(u)).append("\n");
        }

        fileList.setText(
            s.length() == 0 ? "لم يتم اختيار ملفات" : s.toString()
        );
    }

    private void pickFiles() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, PICK_FILES);
    }

    private void pickZip() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, PICK_ZIP);
    }

    private void createZip() {
        if (selected.isEmpty()) {
            message("اختر ملفات أولاً");
            return;
        }

        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType("application/zip");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_TITLE, "ZIP_MASTER.zip");
        startActivityForResult(i, CREATE_ZIP);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);

        if (result != RESULT_OK || data == null) return;

        Uri uri = data.getData();

        if (request == PICK_FILES) {
            selected.clear();

            if (data.getClipData() != null) {
                for (int x = 0; x < data.getClipData().getItemCount(); x++) {
                    selected.add(data.getClipData().getItemAt(x).getUri());
                }
            } else if (uri != null) {
                selected.add(uri);
            }

            refresh();
            root.addView(btn("إنشاء الأرشيف الآن", this::createZip));
            message("تم اختيار الملفات");
        }

        else if (request == CREATE_ZIP && uri != null) {
            new Thread(() -> writeZip(uri)).start();
        }

        else if (request == PICK_ZIP && uri != null) {
            archiveUri = uri;

            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, PICK_DEST);
        }

        else if (request == PICK_DEST && uri != null) {
            new Thread(() -> extractZip(archiveUri, uri)).start();
        }
    }

    private void writeZip(Uri destination) {
        try {
            OutputStream raw = getContentResolver()
                .openOutputStream(destination);

            if (raw == null) throw new IOException("تعذر فتح الملف");

            int total = 0;

            try (ZipOutputStream zip = new ZipOutputStream(raw)) {
                byte[] buffer = new byte[8192];

                for (Uri u : selected) {
                    try (InputStream in =
                        getContentResolver().openInputStream(u)) {

                        if (in == null) continue;

                        zip.putNextEntry(new ZipEntry(nameOf(u)));

                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            zip.write(buffer, 0, n);
                        }

                        zip.closeEntry();
                        total++;
                    }
                }
            }

            final int done = total;
            runOnUiThread(() ->
                message("تم إنشاء ZIP بنجاح! الملفات: " + done)
            );

        } catch (Exception e) {
            runOnUiThread(() ->
                message("خطأ: " + e.getMessage())
            );
        }
    }

    private void extractZip(Uri source, Uri tree) {
        int total = 0;

        try {
            DocumentFile directory =
                DocumentFile.fromTreeUri(this, tree);

            if (directory == null)
                throw new IOException("المجلد غير صالح");

            try (ZipInputStream zip = new ZipInputStream(
                getContentResolver().openInputStream(source))) {

                ZipEntry entry;
                byte[] buffer = new byte[8192];

                while ((entry = zip.getNextEntry()) != null) {
                    String path = entry.getName().replace("\\", "/");

                    if (path.startsWith("/") || path.contains("../")) {
                        throw new IOException("مسار غير آمن");
                    }

                    String[] parts = path.split("/");
                    DocumentFile parent = directory;

                    for (int j = 0; j < parts.length - 1; j++) {
                        if (parts[j].isEmpty()) continue;

                        DocumentFile child =
                            parent.findFile(parts[j]);

                        if (child == null)
                            child = parent.createDirectory(parts[j]);

                        if (child == null)
                            throw new IOException("تعذر إنشاء المجلد");

                        parent = child;
                    }

                    if (entry.isDirectory()) {
                        parent.createDirectory(parts[parts.length - 1]);
                        zip.closeEntry();
                        continue;
                    }

                    String filename = parts[parts.length - 1];
                    if (filename.isEmpty()) {
                        zip.closeEntry();
                        continue;
                    }

                    DocumentFile output =
                        parent.createFile("application/octet-stream", filename);

                    if (output == null)
                        throw new IOException("تعذر إنشاء الملف");

                    try (OutputStream out =
                        getContentResolver().openOutputStream(output.getUri())) {

                        int n;
                        while ((n = zip.read(buffer)) != -1) {
                            out.write(buffer, 0, n);
                        }
                    }

                    total++;
                    zip.closeEntry();
                }
            }

            final int done = total;
            runOnUiThread(() ->
                message("اكتمل الاستخراج! الملفات: " + done)
            );

        } catch (Exception e) {
            runOnUiThread(() ->
                message("خطأ في الاستخراج: " + e.getMessage())
            );
        }
    }
                              }
