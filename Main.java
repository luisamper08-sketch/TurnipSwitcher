package com.turnip.switcher;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class Main extends Activity {
  static final String KEY = "updatable_driver_production_opt_in_apps";
  SharedPreferences p;
  protected void onCreate(Bundle b) { super.onCreate(b); p = getPreferences(0); draw("Ready"); }
  File driver() { return new File(getFilesDir(), "driver.so"); }
  Set<String> apps() { return new TreeSet<>(p.getStringSet("apps", new HashSet<>())); }

  void draw(String msg) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    v.setPadding(32, 160, 32, 64);
    TextView t = new TextView(this);
    t.setText(msg + "\nDriver: " + (driver().exists() ? p.getString("name", "?") : "none"));
    v.addView(t);
    button(v, "Upload driver (.zip or .so)", () -> startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1));
    button(v, "Install module (first time, then reboot)", this::install);
    button(v, "Add app to library", this::pick);
    button(v, "Apply to library apps", this::applyDriver);
    button(v, "Turn off and remove module", () -> su("settings delete global " + KEY
        + "; if [ -d /data/adb/modules/turnip_switcher ]; then touch /data/adb/modules/turnip_switcher/remove; fi", "Off. Reboot to finish."));
    for (String a : apps()) button(v, "Remove " + a, () -> { Set<String> s = apps(); s.remove(a); keep(s); });
    ScrollView s = new ScrollView(this); s.addView(v); setContentView(s);
  }
  void button(LinearLayout v, String label, Runnable r) {
    Button b = new Button(this); b.setText(label); b.setAllCaps(false);
    b.setOnClickListener(x -> r.run()); v.addView(b);
  }
  void keep(Set<String> s) { p.edit().putStringSet("apps", s).apply(); draw("Library changed. Tap Apply."); }

  void pick() {
    PackageManager pm = getPackageManager();
    List<ResolveInfo> l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    String[] names = new String[l.size()];
    for (int i = 0; i < names.length; i++) names[i] = l.get(i).loadLabel(pm) + "\n" + l.get(i).activityInfo.packageName;
    new AlertDialog.Builder(this).setItems(names, (d, i) -> {
      Set<String> s = apps(); s.add(l.get(i).activityInfo.packageName); keep(s);
    }).show();
  }

  protected void onActivityResult(int req, int res, Intent d) {
    if (res != RESULT_OK || d == null) return;
    try (BufferedInputStream in = new BufferedInputStream(getContentResolver().openInputStream(d.getData()))) {
      in.mark(4); boolean zip = in.read() == 'P'; in.reset();
      InputStream src = in;
      if (zip) {
        ZipInputStream z = new ZipInputStream(in); ZipEntry e;
        do { e = z.getNextEntry(); if (e == null) throw new IOException("No Vulkan .so in zip"); }
        while (!(e.getName().endsWith(".so") && e.getName().contains("vulkan")));
        src = z;
      }
      Files.copy(src, driver().toPath(), StandardCopyOption.REPLACE_EXISTING);
      p.edit().putString("name", d.getData().getLastPathSegment()).apply();
      draw("Driver imported. Tap Apply.");
    } catch (Exception e) { draw("Import failed: " + e.getMessage()); }
  }

  void install() {
    su("M=/data/adb/modules/turnip_switcher; A=$M/system/app/TurnipSwitcher; mkdir -p $A; rm -f $M/remove; "
      + "cp '" + getPackageCodePath() + "' $A/TurnipSwitcher.apk; "
      + "printf 'id=turnip_switcher\\nname=Turnip Switcher\\nversion=1\\nversionCode=1\\nauthor=me\\ndescription=Per-app Turnip\\n' > $M/module.prop; "
      + "echo ro.gfx.driver.0=" + getPackageName() + " > $M/system.prop; "
      + "chmod 755 $M/system $M/system/app $A; chmod 644 $A/*.apk; chcon -R u:object_r:system_file:s0 $M/system",
      "Module installed. Reboot now.");
  }

  void applyDriver() {
    if (!driver().exists()) { draw("Upload a driver first."); return; }
    String dir = getApplicationInfo().nativeLibraryDir;
    StringBuilder c = new StringBuilder("if [ \"$(getprop ro.gfx.driver.0)\" != " + getPackageName()
      + " ]; then echo Install module and reboot first; exit 1; fi; "
      + "for n in \"$(getprop ro.hardware.vulkan)\" \"$(getprop ro.board.platform)\"; do if [ -n \"$n\" ]; then "
      + "f=" + dir + "/vulkan.$n.so; cp " + driver() + " $f; chmod 644 $f; chcon u:object_r:apk_data_file:s0 $f; fi; done; ");
    Set<String> s = apps();
    c.append(s.isEmpty() ? "settings delete global " + KEY : "settings put global " + KEY + " " + String.join(",", s));
    for (String a : s) c.append("; am force-stop ").append(a);
    su(c.toString(), "Applied. Open your app.");
  }

  void su(String cmd, String ok) {
    new Thread(() -> {
      String m;
      try {
        Process pr = new ProcessBuilder("su", "-c", "set -e; " + cmd).redirectErrorStream(true).start();
        Scanner sc = new Scanner(pr.getInputStream()).useDelimiter("\\A");
        String out = sc.hasNext() ? sc.next() : "";
        m = pr.waitFor() == 0 ? ok : "Failed: " + out;
      } catch (Exception e) { m = "No root: " + e.getMessage(); }
      String f = m; runOnUiThread(() -> draw(f));
    }).start();
  }
}
