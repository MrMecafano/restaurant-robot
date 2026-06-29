package com.ainirobot.robotos;

import android.content.Context;
import android.content.SharedPreferences;

import com.ainirobot.coreservice.client.actionbean.Pose;

public class LocationStore {

    private static final String PREFS = "robot_locations";

    public static void save(Context ctx, String name, float x, float y, float theta) {
        SharedPreferences.Editor e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putFloat(name + "_x", x);
        e.putFloat(name + "_y", y);
        e.putFloat(name + "_t", theta);
        e.apply();
    }

    public static Pose load(Context ctx, String name) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!p.contains(name + "_x")) return null;
        float x = p.getFloat(name + "_x", 0f);
        float y = p.getFloat(name + "_y", 0f);
        float t = p.getFloat(name + "_t", 0f);
        return new Pose(x, y, t);
    }

    public static boolean has(Context ctx, String name) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(name + "_x");
    }
}
