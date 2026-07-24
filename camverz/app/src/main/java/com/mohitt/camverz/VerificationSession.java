package com.mohitt.camverz;

import android.graphics.Bitmap;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;

/**
 * Clean holder for 3 captured images
 * Mimics Python's manual image loading approach
 */
public class VerificationSession {
    private static final String TAG = "VerificationSession";
    
    private Bitmap front;
    private Bitmap left;
    private Bitmap right;
    
    private File sessionDir;

    public VerificationSession(File sessionDir) {
        this.sessionDir = sessionDir;
        if (!sessionDir.exists()) {
            sessionDir.mkdirs();
        }
    }

    /**
     * Save bitmap as JPEG and store reference
     */
    public void setFront(Bitmap bitmap) {
        this.front = bitmap;
        saveImage(bitmap, "front");
    }

    public void setLeft(Bitmap bitmap) {
        this.left = bitmap;
        saveImage(bitmap, "left");
    }

    public void setRight(Bitmap bitmap) {
        this.right = bitmap;
        saveImage(bitmap, "right");
    }

    /**
     * Save bitmap to file (Python style)
     * front.jpg, left.jpg, right.jpg
     */
    private void saveImage(Bitmap bitmap, String name) {
        if (bitmap == null) {
            Log.e(TAG, "Cannot save: bitmap is null");
            return;
        }

        try {
            File file = new File(sessionDir, name + ".jpg");
            FileOutputStream out = new FileOutputStream(file);
            bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out);
            out.flush();
            out.close();

            Log.d(TAG, "✅ Saved: " + file.getAbsolutePath() + " (" + (file.length() / 1024) + " KB)");
        } catch (Exception e) {
            Log.e(TAG, "Error saving image: " + e.getMessage());
        }
    }

    /**
     * Check if all 3 images captured
     */
    public boolean isComplete() {
        return front != null && left != null && right != null;
    }

    /**
     * Get bitmaps for inference
     */
    public Bitmap getFront() { return front; }
    public Bitmap getLeft() { return left; }
    public Bitmap getRight() { return right; }

    /**
     * Get file paths (for manual loading if needed)
     */
    public File getFrontFile() { return new File(sessionDir, "front.jpg"); }
    public File getLeftFile() { return new File(sessionDir, "left.jpg"); }
    public File getRightFile() { return new File(sessionDir, "right.jpg"); }

    /**
     * Clear session
     */
    public void clear() {
        front = null;
        left = null;
        right = null;
    }

    /**
     * Delete all files
     */
    public void deleteFiles() {
        try {
            getFrontFile().delete();
            getLeftFile().delete();
            getRightFile().delete();
            Log.d(TAG, "🗑️ Cleaned up session files");
        } catch (Exception e) {
            Log.e(TAG, "Error cleaning files: " + e.getMessage());
        }
    }
}
