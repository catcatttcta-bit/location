package app.exitcountry;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class NetReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Sched.screenOn(context) && Sched.widgetIds(context).length > 0) {
            ConnectionCheck.start(context, goAsync(), 1500);
        }
    }
}
