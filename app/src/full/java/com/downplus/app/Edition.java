package com.downplus.app;
class Edition {
  static final String NAME = "Full (with FFmpeg)";
  static final boolean MERGE = true;
  static final String FORMAT = "bv*[height<=720][ext=mp4]+ba[ext=m4a]/b[height<=720][ext=mp4]/bv*[height<=720]+ba/b[height<=720]/b";
  static final String NOTICE = "- FFmpeg build from Termux packages (GPLv3, built with --enable-gpl --enable-version3): https://ffmpeg.org\n";
  static void init(android.app.Application a) throws Exception { com.yausername.ffmpeg.FFmpeg.getInstance().init(a); }
}
