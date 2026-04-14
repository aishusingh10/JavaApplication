-- Create the database if it doesn't already exist
CREATE DATABASE IF NOT EXISTS BANK;

-- Switch to using that database
USE BANK;

-- Create the customer table
-- ac_no     : auto-incrementing primary key (account number)
-- cname     : unique username, cannot be null
-- balance   : starts at 1000 by default
-- pass_code : numeric password
CREATE TABLE IF NOT EXISTS customer (
    ac_no     INT         NOT NULL AUTO_INCREMENT,
    cname     VARCHAR(45) UNIQUE NOT NULL,
    balance   INT         DEFAULT 1000,
    pass_code INT         NOT NULL,
    PRIMARY KEY (ac_no)
);