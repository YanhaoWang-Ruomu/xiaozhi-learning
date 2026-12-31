-- Administrative bootstrap. Use a separate least-privilege account for the application.
CREATE DATABASE IF NOT EXISTS enterprise_support
    CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin;
USE enterprise_support;
