package com.miroir.application.styling.command;

import com.miroir.application.shared.UseCaseRequest.Upload;
import java.util.*;

/** Supported upload slots for virtual try-on. */
public record TryOnUploads(
        Upload modelImage, Upload image, Upload dressImage, Upload upperImage, Upload lowerImage) {

    public static TryOnUploads fromLegacy(Map<String, Upload> files) {
        return new TryOnUploads(
                files.get("modelImage"),
                files.get("image"),
                files.get("dressImage"),
                files.get("upperImage"),
                files.get("lowerImage"));
    }
}
