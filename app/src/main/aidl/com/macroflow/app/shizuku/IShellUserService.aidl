package com.macroflow.app.shizuku;

interface IShellUserService {
    String execute(String command) = 1;
    void destroy() = 16777114;
}
