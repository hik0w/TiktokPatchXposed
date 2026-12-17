package com.golda.patchertiktok;

import android.app.Activity;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.golda.patchertiktok.I18n.S;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** Only invoked for an item the user held. Nothing is fetched, opened or copied on detection. */
final class TextActions {
    private TextActions() { }

    static final class Choice {
        final String body;
        final List<String> links;
        final S title;

        Choice(String body, boolean message) {
            this.body = body;
            links = BioLinks.find(body);
            title = message ? S.MESSAGE_LINKS : links.isEmpty() ? S.SELECT_TEXT : S.TEXT_AND_LINKS;
        }

        void show(Activity activity) {
            boolean message = title == S.MESSAGE_LINKS;
            String setting = message ? Prefs.MESSAGE_LINKS : Prefs.COMMENT_ACTIONS;
            if (activity == null || activity.isFinishing() || activity.isDestroyed() || !Prefs.on(setting)) return;
            List<DownloadSheet.Row> rows = new ArrayList<>();
            for (String url : links) {
                String domain = BioLinks.label(url);
                if (domain == null) return;
                String open = String.format(I18n.labelLocale(), I18n.get(S.OPEN_BIO_LINK), domain);
                DownloadSheet.Row row = new DownloadSheet.Row(open, url, Glyph.Kind.GLOBE, 0, false);
                row.arrow = false;
                rows.add(row);
            }
            if (!message) {
                DownloadSheet.Row copy = new DownloadSheet.Row(I18n.get(S.COPY_TEXT), null, Glyph.Kind.TEXT, 0, false);
                copy.arrow = false;
                rows.add(copy);
            }
            if (rows.isEmpty()) return;
            DownloadSheet.showText(activity, I18n.get(title), message ? null : body, rows, which -> {
                if (!Prefs.on(setting) || activity.isDestroyed() || activity.isFinishing()) return;
                if (!message && which == links.size()) RegionCard.copy(activity, body);
                else if (which >= 0 && which < links.size() && !ExternalLinks.openBrowser(activity, links.get(which)))
                    Toast.makeText(activity, I18n.get(S.BROWSER_FAILED), Toast.LENGTH_SHORT).show();
            });
        }
    }

    static Choice comment(Object model) {
        if (!Prefs.on(Prefs.COMMENT_ACTIONS)) return null;
        Object raw = Reflect.call(model, "getText");
        if (!(raw instanceof String)) return null;
        String body = (String) raw;
        if (body.length() > 8192 || body.trim().isEmpty()) return null;
        return new Choice(body, false);
    }

    /** Keep just the pressed bubble, never walk the conversation list or read a message store. */
    static final class Message {
        final WeakReference<TextView> target;
        final Choice choice;

        Message(TextView view, Choice choice) {
            this.target = new WeakReference<>(view);
            this.choice = choice;
        }

        boolean current() {
            TextView view = target.get();
            return Prefs.on(Prefs.MESSAGE_LINKS) && view != null && view.isShown()
                    && view.getGlobalVisibleRect(new Rect()) && TextUtils.equals(choice.body, view.getText());
        }
    }

    static Message message(View bubble) {
        if (!Prefs.on(Prefs.MESSAGE_LINKS) || bubble == null || !bubble.isShown()) return null;
        java.util.ArrayDeque<View> pending = new java.util.ArrayDeque<>();
        pending.add(bubble);
        Message match = null;
        int visited = 0;
        while (!pending.isEmpty()) {
            View view = pending.removeFirst();
            if (++visited > 48 || Views.isRecycler(view)) return null;
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f || view instanceof EditText) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                if (group.getChildCount() + pending.size() + visited > 48) return null;
                for (int i = 0; i < group.getChildCount(); i++) pending.addLast(group.getChildAt(i));
            } else if (view instanceof TextView) {
                TextView label = (TextView) view;
                CharSequence shown = label.getText();
                if (shown == null || shown.length() == 0 || shown.length() > 8192
                        || TextUtils.indexOf(shown, '.') < 0 || label.getTransformationMethod()
                        instanceof android.text.method.PasswordTransformationMethod
                        || !label.getGlobalVisibleRect(new Rect())) continue;
                android.text.Layout layout = label.getLayout();
                if (layout == null || layout.getLineCount() == 0
                        || layout.getEllipsisCount(layout.getLineCount() - 1) != 0) continue;
                Choice choice = new Choice(shown.toString(), true);
                if (choice.links.isEmpty()) continue;
                // A quoted reply and the current message can both contain links. Avoid guessing.
                if (match != null) return null;
                match = new Message(label, choice);
            }
        }
        return match;
    }
}
