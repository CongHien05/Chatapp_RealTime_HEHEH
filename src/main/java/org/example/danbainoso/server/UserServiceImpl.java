package org.example.danbainoso.server;

import org.example.danbainoso.database.UserDAO; // Giả sử bạn đã có UserDAO
import org.example.danbainoso.shared.UserService;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

public class UserServiceImpl extends UnicastRemoteObject implements UserService {

    private final UserDAO userDAO;

    public UserServiceImpl() throws RemoteException {
        super();
        this.userDAO = new UserDAO(); // Khởi tạo UserDAO
        LoggerUtil.info("UserServiceImpl initialized");
    }

    @Override
    public User getUserByUsername(String username) throws RemoteException {
        try {
            return userDAO.findByUsername(username);
        } catch (Exception e) {
            LoggerUtil.error("Error finding user by username: " + username, e);
            throw new RemoteException("Failed to find user", e);
        }
    }
}