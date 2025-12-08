package org.example.danbainoso.shared;

import org.example.danbainoso.shared.models.User;
import java.rmi.Remote;
import java.rmi.RemoteException;

public interface UserService extends Remote {
    /**
     * Tìm kiếm người dùng bằng username.
     * @param username Username cần tìm.
     * @return Đối tượng User nếu tìm thấy, ngược lại trả về null.
     */
    User getUserByUsername(String username) throws RemoteException;
}