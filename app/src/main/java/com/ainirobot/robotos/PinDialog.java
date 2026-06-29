package com.ainirobot.robotos;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;

public class PinDialog {

    private static final String PREFS    = "robot_locations";
    private static final String KEY_PIN  = "admin_pin";
    private static final String DEFAULT  = "1234";

    public interface Callback {
        void onSuccess();
    }

    /** Show the PIN dialog. Calls callback only if correct PIN is entered. */
    public static void show(Context context, String subtitle, Callback callback) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_pin);
        dialog.setCancelable(false);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        TextView subtitleView = dialog.findViewById(R.id.pin_subtitle);
        TextView errorView    = dialog.findViewById(R.id.pin_error);
        subtitleView.setText(subtitle);

        View[] dots = {
            dialog.findViewById(R.id.dot1),
            dialog.findViewById(R.id.dot2),
            dialog.findViewById(R.id.dot3),
            dialog.findViewById(R.id.dot4)
        };

        StringBuilder input = new StringBuilder();

        View.OnClickListener digitListener = v -> {
            if (input.length() >= 4) return;
            String digit = ((Button) v).getText().toString();
            input.append(digit);
            errorView.setVisibility(View.INVISIBLE);
            updateDots(dots, input.length());

            if (input.length() == 4) {
                String stored = getPin(context);
                if (input.toString().equals(stored)) {
                    dialog.dismiss();
                    callback.onSuccess();
                } else {
                    errorView.setText("Wrong PIN. Try again.");
                    errorView.setVisibility(View.VISIBLE);
                    input.setLength(0);
                    updateDots(dots, 0);
                }
            }
        };

        int[] keyIds = {
            R.id.key0, R.id.key1, R.id.key2, R.id.key3,
            R.id.key4, R.id.key5, R.id.key6, R.id.key7,
            R.id.key8, R.id.key9
        };
        for (int id : keyIds) {
            dialog.findViewById(id).setOnClickListener(digitListener);
        }

        dialog.findViewById(R.id.key_back).setOnClickListener(v -> {
            if (input.length() > 0) {
                input.deleteCharAt(input.length() - 1);
                updateDots(dots, input.length());
                errorView.setVisibility(View.INVISIBLE);
            }
        });

        dialog.findViewById(R.id.key_cancel).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private static void updateDots(View[] dots, int filled) {
        for (int i = 0; i < dots.length; i++) {
            dots[i].setBackgroundResource(
                i < filled ? R.drawable.pin_dot_filled : R.drawable.pin_dot_empty
            );
        }
    }

    public static String getPin(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                      .getString(KEY_PIN, DEFAULT);
    }

    public static void setPin(Context context, String pin) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
               .edit().putString(KEY_PIN, pin).apply();
    }

    /**
     * 3-step change-PIN flow: verify current → enter new → confirm new.
     * Shows a Toast on success.
     */
    public static void showChangePinFlow(Context context) {
        show(context, "Enter current PIN to continue", () ->
            showEntry(context, "Enter new 4-digit PIN", newPin ->
                showEntry(context, "Confirm new PIN", confirmPin -> {
                    if (newPin.equals(confirmPin)) {
                        setPin(context, newPin);
                        android.widget.Toast.makeText(context,
                            "PIN changed successfully", android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        android.widget.Toast.makeText(context,
                            "PINs did not match. Try again.", android.widget.Toast.LENGTH_SHORT).show();
                    }
                })
            )
        );
    }

    /** Like show() but accepts any 4-digit entry (no validation against stored PIN). */
    private static void showEntry(Context context, String subtitle,
                                   java.util.function.Consumer<String> onEntered) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_pin);
        dialog.setCancelable(false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        ((TextView) dialog.findViewById(R.id.pin_subtitle)).setText(subtitle);
        TextView errorView = dialog.findViewById(R.id.pin_error);

        View[] dots = {
            dialog.findViewById(R.id.dot1), dialog.findViewById(R.id.dot2),
            dialog.findViewById(R.id.dot3), dialog.findViewById(R.id.dot4)
        };

        StringBuilder input = new StringBuilder();

        View.OnClickListener digitListener = v -> {
            if (input.length() >= 4) return;
            input.append(((Button) v).getText().toString());
            errorView.setVisibility(View.INVISIBLE);
            updateDots(dots, input.length());
            if (input.length() == 4) {
                dialog.dismiss();
                onEntered.accept(input.toString());
            }
        };

        int[] keyIds = { R.id.key0, R.id.key1, R.id.key2, R.id.key3,
                         R.id.key4, R.id.key5, R.id.key6, R.id.key7,
                         R.id.key8, R.id.key9 };
        for (int id : keyIds) dialog.findViewById(id).setOnClickListener(digitListener);

        dialog.findViewById(R.id.key_back).setOnClickListener(v -> {
            if (input.length() > 0) {
                input.deleteCharAt(input.length() - 1);
                updateDots(dots, input.length());
            }
        });
        dialog.findViewById(R.id.key_cancel).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }
}
