package com.mk.codemobile;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/**
 * Widget de acoes rapidas da tela inicial (1.4.1): Nova conversa,
 * Ultima conversa, Ultimo projeto e Abrir app. Cada toque abre a
 * MainActivity com a acao interna (sem token/chave/caminho).
 */
public class QuickActionsWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager,
                         int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            manager.updateAppWidget(id, buildViews(context));
        }
    }

    private RemoteViews buildViews(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_quick_actions);
        views.setOnClickPendingIntent(R.id.widget_new_chat,
                actionIntent(context, WidgetTools.ACTION_NEW_CHAT, 1));
        views.setOnClickPendingIntent(R.id.widget_last_chat,
                actionIntent(context, WidgetTools.ACTION_LAST_CHAT, 2));
        views.setOnClickPendingIntent(R.id.widget_last_project,
                actionIntent(context, WidgetTools.ACTION_LAST_PROJECT, 3));
        views.setOnClickPendingIntent(R.id.widget_open_app,
                actionIntent(context, WidgetTools.ACTION_OPEN_APP, 4));
        return views;
    }

    private PendingIntent actionIntent(Context context, String action,
                                       int requestCode) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.setAction("com.mk.codemobile.WIDGET_" + action);
        intent.putExtra(WidgetTools.EXTRA_ACTION, action);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }
}
