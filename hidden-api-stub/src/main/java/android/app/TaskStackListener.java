package android.app;

import android.os.RemoteException;

public abstract class TaskStackListener extends ITaskStackListener.Stub {
    public TaskStackListener() {
        super();
    }

    @Override
    public void onTaskStackChanged() throws RemoteException {
    }
}
