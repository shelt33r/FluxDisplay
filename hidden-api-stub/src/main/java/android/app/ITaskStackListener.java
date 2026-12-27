package android.app;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteException;

public interface ITaskStackListener extends IInterface {
    void onTaskStackChanged() throws RemoteException;

    abstract class Stub extends Binder implements ITaskStackListener {
        public Stub() {
            throw new RuntimeException("Stub!");
        }

        public static ITaskStackListener asInterface(IBinder obj) {
            throw new RuntimeException("Stub!");
        }

        @Override
        public IBinder asBinder() {
            return this;
        }
    }
}
