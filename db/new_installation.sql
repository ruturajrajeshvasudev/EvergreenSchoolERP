-- A NEW, EMPTY installation: all tables, the twelve modules and the year procedures (MySQL 8)
--
-- Only for a new database, for example on the live server. Never run it on a database
-- that is in use. It is the same as the scripts 001 to 019 together, so none of them has
-- to be run after it. The first start of the backend then creates the user "root" with
-- the password from ROOT_PASSWORD.
--
--   mysql -u root -p -e "CREATE DATABASE evergreen_school"
--   mysql -u root -p evergreen_school < db/new_installation.sql

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE `academic_years` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `year_name` varchar(50) NOT NULL,
  `year_label` varchar(20) NOT NULL,
  `start_date` date NOT NULL,
  `end_date` date NOT NULL,
  `school_start_time` time DEFAULT NULL,
  `school_end_time` time DEFAULT NULL,
  `status` varchar(20) NOT NULL,
  `current_school_id` bigint GENERATED ALWAYS AS (if((`status` = _utf8mb4'CURRENT'),`school_id`,NULL)) STORED,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_academic_years_school_name` (`school_id`,`year_name`),
  UNIQUE KEY `uk_academic_years_current` (`current_school_id`),
  CONSTRAINT `fk_academic_years_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `ck_academic_years_dates` CHECK ((`end_date` > `start_date`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `class_attendance` (
  `class_id` bigint NOT NULL,
  `attendance_date` date NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `school_id` bigint NOT NULL,
  `student_ids` json NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`class_id`,`attendance_date`),
  KEY `idx_class_attendance_school_date` (`school_id`,`attendance_date`),
  CONSTRAINT `fk_class_attendance_class` FOREIGN KEY (`class_id`) REFERENCES `school_classes` (`id`),
  CONSTRAINT `fk_class_attendance_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `common_exception_capture` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint DEFAULT NULL,
  `api` varchar(300) NOT NULL,
  `exception_name` varchar(255) NOT NULL,
  `stack_trace` text NOT NULL,
  `occurred_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_common_exception_capture_occurred_at` (`occurred_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `exam_classes` (
  `exam_id` bigint NOT NULL,
  `class_id` bigint NOT NULL,
  `school_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL,
  `student_ids` json DEFAULT NULL,
  `locked_by` bigint DEFAULT NULL,
  `locked_at` datetime(6) DEFAULT NULL,
  `reopened_by` bigint DEFAULT NULL,
  `reopened_at` datetime(6) DEFAULT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`exam_id`,`class_id`),
  KEY `idx_exam_classes_class` (`class_id`),
  CONSTRAINT `fk_exam_classes_exam` FOREIGN KEY (`exam_id`) REFERENCES `exams` (`id`),
  CONSTRAINT `fk_exam_classes_class` FOREIGN KEY (`class_id`) REFERENCES `school_classes` (`id`),
  CONSTRAINT `fk_exam_classes_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `exam_marks` (
  `exam_subject_id` bigint NOT NULL,
  `student_id` bigint NOT NULL,
  `school_id` bigint NOT NULL,
  `theory_marks` decimal(6,2) DEFAULT NULL,
  `theory_absent` tinyint(1) NOT NULL,
  `practical_marks` decimal(6,2) DEFAULT NULL,
  `practical_absent` tinyint(1) NOT NULL,
  `not_applicable` tinyint(1) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`exam_subject_id`,`student_id`),
  KEY `idx_exam_marks_student` (`student_id`),
  CONSTRAINT `fk_exam_marks_subject` FOREIGN KEY (`exam_subject_id`) REFERENCES `exam_subjects` (`id`),
  CONSTRAINT `fk_exam_marks_student` FOREIGN KEY (`student_id`) REFERENCES `students` (`id`),
  CONSTRAINT `fk_exam_marks_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `exam_subjects` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `exam_id` bigint NOT NULL,
  `class_id` bigint NOT NULL,
  `subject_id` bigint NOT NULL,
  `theory_max_marks` decimal(6,2) DEFAULT NULL,
  `theory_passing_marks` decimal(6,2) DEFAULT NULL,
  `practical_max_marks` decimal(6,2) DEFAULT NULL,
  `practical_passing_marks` decimal(6,2) DEFAULT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_exam_subjects_exam_subject` (`exam_id`,`subject_id`),
  KEY `idx_exam_subjects_exam_class` (`exam_id`,`class_id`),
  CONSTRAINT `fk_exam_subjects_class` FOREIGN KEY (`exam_id`, `class_id`) REFERENCES `exam_classes` (`exam_id`, `class_id`),
  CONSTRAINT `fk_exam_subjects_subject` FOREIGN KEY (`subject_id`) REFERENCES `subjects` (`id`),
  CONSTRAINT `fk_exam_subjects_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `exams` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `academic_year_id` bigint NOT NULL,
  `exam_name` varchar(100) NOT NULL,
  `description` varchar(500) DEFAULT NULL,
  `start_date` date NOT NULL,
  `end_date` date NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_exams_year_name` (`academic_year_id`,`exam_name`),
  CONSTRAINT `fk_exams_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_exams_year` FOREIGN KEY (`academic_year_id`) REFERENCES `academic_years` (`id`),
  CONSTRAINT `ck_exams_dates` CHECK ((`end_date` >= `start_date`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `fee_payments` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `student_fee_id` bigint NOT NULL,
  `academic_year_id` bigint NOT NULL,
  `receipt_number` bigint NOT NULL,
  `amount` decimal(12,2) NOT NULL,
  `payment_date` date NOT NULL,
  `payment_mode` varchar(20) NOT NULL,
  `reference_number` varchar(100) DEFAULT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fee_payments_receipt` (`school_id`,`receipt_number`,`student_fee_id`),
  KEY `fk_fee_payments_student_fee` (`student_fee_id`),
  KEY `fk_fee_payments_year` (`academic_year_id`),
  KEY `idx_fee_payments_school_date` (`school_id`,`payment_date`,`receipt_number`),
  CONSTRAINT `fk_fee_payments_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_fee_payments_student_fee` FOREIGN KEY (`student_fee_id`) REFERENCES `student_fees` (`id`),
  CONSTRAINT `fk_fee_payments_year` FOREIGN KEY (`academic_year_id`) REFERENCES `academic_years` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `fee_receipt_counters` (
  `school_id` bigint NOT NULL,
  `last_number` bigint NOT NULL,
  PRIMARY KEY (`school_id`),
  CONSTRAINT `fk_fee_receipt_counters_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `fee_structure_items` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `fee_structure_id` bigint NOT NULL,
  `fee_type_id` bigint NOT NULL,
  `amount` decimal(12,2) NOT NULL,
  `due_date` date NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fee_structure_items_type` (`fee_structure_id`,`fee_type_id`),
  KEY `fk_fee_structure_items_type` (`fee_type_id`),
  CONSTRAINT `fk_fee_structure_items_structure` FOREIGN KEY (`fee_structure_id`) REFERENCES `fee_structures` (`id`),
  CONSTRAINT `fk_fee_structure_items_type` FOREIGN KEY (`fee_type_id`) REFERENCES `fee_types` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `fee_structures` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `class_id` bigint NOT NULL,
  `structure_name` varchar(100) NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fee_structures_class_name` (`class_id`,`structure_name`),
  KEY `fk_fee_structures_school` (`school_id`),
  CONSTRAINT `fk_fee_structures_class` FOREIGN KEY (`class_id`) REFERENCES `school_classes` (`id`),
  CONSTRAINT `fk_fee_structures_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `fee_types` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `fee_name` varchar(100) NOT NULL,
  `charge_frequency` varchar(20) NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fee_types_school_name` (`school_id`,`fee_name`),
  CONSTRAINT `fk_fee_types_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `grade_ranges` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `academic_year_id` bigint NOT NULL,
  `grade_name` varchar(10) NOT NULL,
  `min_percentage` decimal(5,2) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_grade_ranges_year_name` (`academic_year_id`,`grade_name`),
  UNIQUE KEY `uk_grade_ranges_year_percentage` (`academic_year_id`,`min_percentage`),
  CONSTRAINT `fk_grade_ranges_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_grade_ranges_year` FOREIGN KEY (`academic_year_id`) REFERENCES `academic_years` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `holidays` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `holiday_date` date NOT NULL,
  `holiday_name` varchar(100) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_holidays_school_date` (`school_id`,`holiday_date`),
  CONSTRAINT `fk_holidays_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `hrms_settings` (
  `school_id` bigint NOT NULL,
  `weekly_offs` varchar(100) NOT NULL,
  `leave_year_start_month` tinyint NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`school_id`),
  CONSTRAINT `fk_hrms_settings_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `leave_requests` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `leave_type_id` bigint NOT NULL,
  `start_date` date NOT NULL,
  `end_date` date NOT NULL,
  `half_day` tinyint(1) NOT NULL,
  `days` decimal(4,1) NOT NULL,
  `reason` varchar(500) NOT NULL,
  `needs_hr_approval` tinyint(1) NOT NULL,
  `status` varchar(20) NOT NULL,
  `manager_approved_by` bigint DEFAULT NULL,
  `manager_approved_at` datetime(6) DEFAULT NULL,
  `decided_by` bigint DEFAULT NULL,
  `decided_at` datetime(6) DEFAULT NULL,
  `decision_note` varchar(500) DEFAULT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_leave_requests_user_start` (`user_id`,`start_date`),
  KEY `idx_leave_requests_school_status` (`school_id`,`status`,`start_date`),
  KEY `fk_leave_requests_type` (`leave_type_id`),
  CONSTRAINT `fk_leave_requests_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_leave_requests_type` FOREIGN KEY (`leave_type_id`) REFERENCES `leave_types` (`id`),
  CONSTRAINT `fk_leave_requests_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `ck_leave_requests_dates` CHECK ((`end_date` >= `start_date`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `leave_types` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `type_name` varchar(100) NOT NULL,
  `days_per_year` decimal(4,1) DEFAULT NULL,
  `needs_hr_approval` tinyint(1) NOT NULL,
  `long_leave` tinyint(1) NOT NULL,
  `paid` tinyint(1) NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_leave_types_school_name` (`school_id`,`type_name`),
  CONSTRAINT `fk_leave_types_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `modules` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `module_key` varchar(100) NOT NULL,
  `module_name` varchar(150) NOT NULL,
  `status` varchar(20) NOT NULL,
  `description` varchar(255) DEFAULT NULL,
  `always_included` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKt9f0t2djrj3vu2ncooddlkqim` (`module_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `refresh_tokens` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  `ip_address` varchar(45) DEFAULT NULL,
  `refresh_token_hash` varchar(64) NOT NULL,
  `revoked_at` datetime(6) DEFAULT NULL,
  `status` enum('ACTIVE','EXPIRED','REVOKED') NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `user_id` bigint NOT NULL,
  `session_version` bigint NOT NULL DEFAULT '0',
  `previous_token_hash` varchar(64) DEFAULT NULL,
  `rotated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKhta8cft3wqt4omsk9699quyei` (`refresh_token_hash`),
  UNIQUE KEY `UK7tdcd6ab5wsgoudnvj7xf1b7l` (`user_id`),
  KEY `idx_refresh_tokens_previous` (`previous_token_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `role_module_mapping` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `role_id` bigint NOT NULL,
  `school_module_mapping_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_module_mapping_role_module` (`role_id`,`school_module_mapping_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `school_classes` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `academic_year_id` bigint NOT NULL,
  `class_name` varchar(100) NOT NULL,
  `section_name` varchar(20) DEFAULT NULL,
  `section_key` varchar(20) GENERATED ALWAYS AS (ifnull(`section_name`,_utf8mb4'')) STORED,
  `room` varchar(50) DEFAULT NULL,
  `display_order` int NOT NULL,
  `section_capacity` int NOT NULL,
  `class_teacher_id` bigint DEFAULT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  `promotion_status` varchar(20) DEFAULT NULL,
  `promotion_requested_by` bigint DEFAULT NULL,
  `promotion_requested_at` datetime(6) DEFAULT NULL,
  `promotion_decided_by` bigint DEFAULT NULL,
  `promotion_decided_at` datetime(6) DEFAULT NULL,
  `promotion_note` varchar(300) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_school_classes_year_section` (`academic_year_id`,`class_name`,`section_key`),
  KEY `fk_school_classes_class_teacher` (`class_teacher_id`),
  CONSTRAINT `fk_school_classes_class_teacher` FOREIGN KEY (`class_teacher_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_school_classes_year` FOREIGN KEY (`academic_year_id`) REFERENCES `academic_years` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `school_events` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `heading` varchar(150) NOT NULL,
  `description` varchar(500) DEFAULT NULL,
  `start_date` date NOT NULL,
  `end_date` date NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_school_events_school_date_heading` (`school_id`,`start_date`,`heading`),
  CONSTRAINT `fk_school_events_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `ck_school_events_dates` CHECK ((`end_date` >= `start_date`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `school_module_mapping` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `module_id` bigint NOT NULL,
  `school_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_school_module_mapping_school_module` (`school_id`,`module_id`),
  CONSTRAINT `fk_school_module_mapping_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `school_roles` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `role_name` varchar(150) NOT NULL,
  `school_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_school_roles_school_role_name` (`school_id`,`role_name`),
  KEY `fk_school_roles_school` (`school_id`),
  CONSTRAINT `fk_school_roles_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `schools` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `activation_end_date` date NOT NULL,
  `activation_start_date` date NOT NULL,
  `address_line1` varchar(255) NOT NULL,
  `address_line2` varchar(255) DEFAULT NULL,
  `board` varchar(50) NOT NULL,
  `city` varchar(100) NOT NULL,
  `contact_number` varchar(25) NOT NULL,
  `contact_person` varchar(150) NOT NULL,
  `country` varchar(100) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `deleted_at` datetime(6) DEFAULT NULL,
  `email` varchar(150) NOT NULL,
  `pincode` varchar(20) NOT NULL,
  `school_id` varchar(32) DEFAULT NULL,
  `school_name` varchar(200) NOT NULL,
  `school_package` varchar(50) NOT NULL,
  `state` varchar(100) NOT NULL,
  `status` enum('ACTIVE','EXPIRED','INACTIVE','SUSPENDED') NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `website` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKjwg1c30unxe6ee4ssancp14qh` (`email`),
  UNIQUE KEY `UKsuo04rpd922v0xynu7aiwpekd` (`school_id`),
  KEY `idx_schools_status_deleted` (`status`,`deleted_at`),
  KEY `idx_schools_city_state` (`city`,`state`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `staff_attendance` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `attendance_date` date NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_staff_attendance_user_date` (`user_id`,`attendance_date`),
  KEY `fk_staff_attendance_school` (`school_id`),
  CONSTRAINT `fk_staff_attendance_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_staff_attendance_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `student_absences` (
  `class_id` bigint NOT NULL,
  `attendance_date` date NOT NULL,
  `student_id` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `school_id` bigint NOT NULL,
  PRIMARY KEY (`class_id`,`attendance_date`,`student_id`),
  UNIQUE KEY `uk_student_absences_student_date` (`student_id`,`attendance_date`),
  KEY `idx_student_absences_school_date` (`school_id`,`attendance_date`),
  CONSTRAINT `fk_student_absences_day` FOREIGN KEY (`class_id`, `attendance_date`) REFERENCES `class_attendance` (`class_id`, `attendance_date`),
  CONSTRAINT `fk_student_absences_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_student_absences_student` FOREIGN KEY (`student_id`) REFERENCES `students` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `student_academic_mapping` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `student_id` bigint NOT NULL,
  `academic_year_id` bigint NOT NULL,
  `class_id` bigint NOT NULL,
  `roll_number` varchar(20) DEFAULT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'ACTIVE',
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  `promotion_decision` varchar(20) DEFAULT NULL,
  `next_class_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_student_academic_mapping_year` (`student_id`,`academic_year_id`),
  UNIQUE KEY `uk_student_academic_mapping_roll` (`class_id`,`roll_number`),
  KEY `fk_student_academic_mapping_school` (`school_id`),
  KEY `fk_student_academic_mapping_year` (`academic_year_id`),
  KEY `fk_student_academic_mapping_next_class` (`next_class_id`),
  CONSTRAINT `fk_student_academic_mapping_class` FOREIGN KEY (`class_id`) REFERENCES `school_classes` (`id`),
  CONSTRAINT `fk_student_academic_mapping_next_class` FOREIGN KEY (`next_class_id`) REFERENCES `school_classes` (`id`),
  CONSTRAINT `fk_student_academic_mapping_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_student_academic_mapping_student` FOREIGN KEY (`student_id`) REFERENCES `students` (`id`),
  CONSTRAINT `fk_student_academic_mapping_year` FOREIGN KEY (`academic_year_id`) REFERENCES `academic_years` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `student_fees` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `student_id` bigint NOT NULL,
  `academic_year_id` bigint NOT NULL,
  `fee_structure_id` bigint NOT NULL,
  `fee_type_id` bigint NOT NULL,
  `charge_period` varchar(50) NOT NULL,
  `structure_amount` decimal(12,2) NOT NULL,
  `amount` decimal(12,2) NOT NULL,
  `paid_amount` decimal(12,2) NOT NULL DEFAULT '0.00',
  `due_date` date NOT NULL,
  `note` varchar(300) DEFAULT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_student_fees_period` (`student_id`,`fee_type_id`,`charge_period`),
  KEY `fk_student_fees_school` (`school_id`),
  KEY `fk_student_fees_year` (`academic_year_id`),
  KEY `fk_student_fees_structure` (`fee_structure_id`),
  KEY `fk_student_fees_type` (`fee_type_id`),
  CONSTRAINT `fk_student_fees_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_student_fees_structure` FOREIGN KEY (`fee_structure_id`) REFERENCES `fee_structures` (`id`),
  CONSTRAINT `fk_student_fees_student` FOREIGN KEY (`student_id`) REFERENCES `students` (`id`),
  CONSTRAINT `fk_student_fees_type` FOREIGN KEY (`fee_type_id`) REFERENCES `fee_types` (`id`),
  CONSTRAINT `fk_student_fees_year` FOREIGN KEY (`academic_year_id`) REFERENCES `academic_years` (`id`),
  CONSTRAINT `ck_student_fees_paid` CHECK (((`paid_amount` >= 0) and (`paid_amount` <= `amount`)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `student_guardians` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `student_id` bigint NOT NULL,
  `guardian_name` varchar(150) NOT NULL,
  `relationship` varchar(20) NOT NULL,
  `mobile` varchar(20) NOT NULL,
  `email` varchar(150) DEFAULT NULL,
  `occupation` varchar(100) DEFAULT NULL,
  `is_primary_contact` tinyint(1) NOT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'ACTIVE',
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_student_guardians_student` (`student_id`),
  CONSTRAINT `fk_student_guardians_student` FOREIGN KEY (`student_id`) REFERENCES `students` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `students` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `admission_number` varchar(50) NOT NULL,
  `admission_date` date NOT NULL,
  `first_name` varchar(100) NOT NULL,
  `middle_name` varchar(100) DEFAULT NULL,
  `last_name` varchar(100) DEFAULT NULL,
  `gender` varchar(20) NOT NULL,
  `date_of_birth` date NOT NULL,
  `blood_group` varchar(20) DEFAULT NULL,
  `mobile` varchar(20) DEFAULT NULL,
  `email` varchar(150) DEFAULT NULL,
  `address` varchar(500) DEFAULT NULL,
  `previous_school_name` varchar(200) DEFAULT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'ACTIVE',
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_students_school_admission` (`school_id`,`admission_number`),
  KEY `idx_students_school` (`school_id`),
  CONSTRAINT `fk_students_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `subjects` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `class_id` bigint NOT NULL,
  `subject_name` varchar(100) NOT NULL,
  `subject_code` varchar(30) NOT NULL,
  `department` varchar(100) DEFAULT NULL,
  `teacher_id` bigint DEFAULT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_subjects_class_code` (`class_id`,`subject_code`),
  KEY `fk_subjects_school` (`school_id`),
  KEY `fk_subjects_teacher` (`teacher_id`),
  CONSTRAINT `fk_subjects_class` FOREIGN KEY (`class_id`) REFERENCES `school_classes` (`id`),
  CONSTRAINT `fk_subjects_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_subjects_teacher` FOREIGN KEY (`teacher_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `timetable_periods` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `academic_year_id` bigint NOT NULL,
  `period_type` varchar(20) NOT NULL,
  `period_name` varchar(50) NOT NULL,
  `start_time` time NOT NULL,
  `end_time` time NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_timetable_periods_year` (`academic_year_id`),
  CONSTRAINT `fk_timetable_periods_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_timetable_periods_year` FOREIGN KEY (`academic_year_id`) REFERENCES `academic_years` (`id`),
  CONSTRAINT `ck_timetable_periods_times` CHECK ((`end_time` > `start_time`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `timetable_slots` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `school_id` bigint NOT NULL,
  `class_id` bigint NOT NULL,
  `subject_id` bigint NOT NULL,
  `day_of_week` varchar(10) NOT NULL,
  `period_id` bigint NOT NULL,
  `room` varchar(50) DEFAULT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_timetable_slots_class_day_period` (`class_id`,`day_of_week`,`period_id`),
  KEY `idx_timetable_slots_period_day` (`period_id`,`day_of_week`),
  KEY `idx_timetable_slots_subject` (`subject_id`),
  CONSTRAINT `fk_timetable_slots_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`),
  CONSTRAINT `fk_timetable_slots_class` FOREIGN KEY (`class_id`) REFERENCES `school_classes` (`id`),
  CONSTRAINT `fk_timetable_slots_subject` FOREIGN KEY (`subject_id`) REFERENCES `subjects` (`id`),
  CONSTRAINT `fk_timetable_slots_period` FOREIGN KEY (`period_id`) REFERENCES `timetable_periods` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `user_role_mapping` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `role_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `modified_by` bigint DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_role_mapping_user_role` (`user_id`,`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE `users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `created_by` bigint DEFAULT NULL,
  `email` varchar(150) DEFAULT NULL,
  `first_name` varchar(100) NOT NULL,
  `last_login` datetime(6) DEFAULT NULL,
  `last_name` varchar(100) NOT NULL,
  `mobile` varchar(20) DEFAULT NULL,
  `modified_by` bigint DEFAULT NULL,
  `password_hash` varchar(255) NOT NULL,
  `school_id` bigint DEFAULT NULL,
  `status` enum('ACTIVE','BLOCKED','DELETED') NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `username` varchar(100) NOT NULL,
  `gender` varchar(20) NOT NULL DEFAULT 'NOT_SPECIFIED',
  `date_of_birth` date DEFAULT NULL,
  `address` varchar(500) DEFAULT NULL,
  `employee_code` varchar(50) DEFAULT NULL,
  `department` varchar(100) DEFAULT NULL,
  `employment_type` varchar(30) DEFAULT NULL,
  `joining_date` date DEFAULT NULL,
  `relieving_date` date DEFAULT NULL,
  `reporting_manager_id` bigint DEFAULT NULL,
  `employment_status` varchar(30) DEFAULT 'ACTIVE',
  `emergency_contact_name` varchar(150) DEFAULT NULL,
  `emergency_contact_number` varchar(20) DEFAULT NULL,
  `designation` varchar(100) DEFAULT NULL,
  `staff_type` varchar(20) DEFAULT NULL,
  `must_change_password` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKr43af9ap4edm43mmtq01oddj6` (`username`),
  KEY `idx_users_school_status` (`school_id`,`status`),
  KEY `idx_users_status` (`status`),
  KEY `idx_users_school_id` (`school_id`,`id`),
  KEY `idx_users_reporting_manager` (`reporting_manager_id`),
  CONSTRAINT `fk_users_school` FOREIGN KEY (`school_id`) REFERENCES `schools` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DELIMITER ;;
CREATE PROCEDURE `prepare_academic_year`(
    IN p_school_id BIGINT, IN p_year_name VARCHAR(50), IN p_year_label VARCHAR(20),
    IN p_start_date DATE, IN p_end_date DATE, IN p_copy_from VARCHAR(50))
BEGIN
    DECLARE v_school_id BIGINT;
    DECLARE v_admin_id BIGINT;
    DECLARE v_old_year BIGINT;
    DECLARE v_new_year BIGINT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    
    SET v_school_id = (SELECT id FROM schools
                       WHERE id = p_school_id AND deleted_at IS NULL FOR UPDATE);
    SET v_admin_id = (SELECT id FROM users WHERE username = 'root' AND school_id IS NULL);
    SET v_old_year = (SELECT id FROM academic_years
                      WHERE school_id = p_school_id
                        AND ((p_copy_from IS NULL AND status = 'CURRENT')
                             OR year_name = p_copy_from));

    IF v_school_id IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The school was not found.';
    END IF;

    IF p_copy_from IS NOT NULL AND v_old_year IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The academic year to copy from was not found.';
    END IF;

    IF EXISTS (SELECT 1 FROM academic_years
               WHERE school_id = p_school_id AND year_name = p_year_name) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The school already has this academic year.';
    END IF;

    IF EXISTS (SELECT 1 FROM academic_years
               WHERE school_id = p_school_id
                 AND start_date <= p_end_date AND end_date >= p_start_date) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The dates overlap another academic year of this school.';
    END IF;

    INSERT INTO academic_years
        (school_id, year_name, year_label, start_date, end_date, status, created_by, created_at, updated_at)
    VALUES
        (v_school_id, p_year_name, p_year_label, p_start_date, p_end_date, 'UPCOMING',
         v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6));

    SET v_new_year = LAST_INSERT_ID();

    -- The school timings, without the timetables of the classes
    UPDATE academic_years new_year
    INNER JOIN academic_years old_year
        ON old_year.id = v_old_year
    SET new_year.school_start_time = old_year.school_start_time,
        new_year.school_end_time = old_year.school_end_time
    WHERE new_year.id = v_new_year;

    INSERT INTO timetable_periods
        (school_id, academic_year_id, period_type, period_name, start_time, end_time,
         created_by, created_at, updated_at)
    SELECT p.school_id, v_new_year, p.period_type, p.period_name, p.start_time, p.end_time,
           v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM timetable_periods p
    WHERE p.academic_year_id = v_old_year
    ORDER BY p.start_time;

    
    INSERT INTO grade_ranges
        (school_id, academic_year_id, grade_name, min_percentage, created_by, created_at)
    SELECT g.school_id, v_new_year, g.grade_name, g.min_percentage,
           v_admin_id, CURRENT_TIMESTAMP(6)
    FROM grade_ranges g
    WHERE g.academic_year_id = v_old_year
    ORDER BY g.min_percentage DESC;

    INSERT INTO school_classes
        (school_id, academic_year_id, class_name, section_name, room, display_order,
         section_capacity, class_teacher_id, status, created_by, created_at, updated_at)
    SELECT c.school_id, v_new_year, c.class_name, c.section_name, c.room, c.display_order,
           c.section_capacity, u.id, 'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM school_classes c
    LEFT JOIN users u
        ON u.id = c.class_teacher_id AND u.school_id = c.school_id AND u.status = 'ACTIVE'
    WHERE c.academic_year_id = v_old_year AND c.status = 'ACTIVE';

    
    INSERT INTO subjects
        (school_id, class_id, subject_name, subject_code, department, teacher_id,
         status, created_by, created_at, updated_at)
    SELECT b.school_id, new_class.id, b.subject_name, b.subject_code, b.department, u.id,
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM subjects b
    INNER JOIN school_classes old_class
        ON old_class.id = b.class_id AND old_class.academic_year_id = v_old_year
    INNER JOIN school_classes new_class
        ON new_class.academic_year_id = v_new_year AND new_class.class_name = old_class.class_name
        AND new_class.section_key = old_class.section_key
    LEFT JOIN users u
        ON u.id = b.teacher_id AND u.school_id = b.school_id AND u.status = 'ACTIVE'
    WHERE b.status = 'ACTIVE';

    
    INSERT INTO fee_structures
        (school_id, class_id, structure_name, status, created_by, created_at, updated_at)
    SELECT f.school_id, new_class.id, f.structure_name,
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM fee_structures f
    INNER JOIN school_classes old_class
        ON old_class.id = f.class_id AND old_class.academic_year_id = v_old_year
    INNER JOIN school_classes new_class
        ON new_class.academic_year_id = v_new_year AND new_class.class_name = old_class.class_name
        AND new_class.section_key = old_class.section_key
    WHERE f.status = 'ACTIVE';

    
    INSERT INTO fee_structure_items
        (fee_structure_id, fee_type_id, amount, due_date, status, created_by, created_at, updated_at)
    SELECT new_structure.id, i.fee_type_id, i.amount,
           DATE_ADD(i.due_date, INTERVAL ROUND(DATEDIFF(p_start_date, old_year.start_date) / 30.44) MONTH),
           'ACTIVE', v_admin_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
    FROM fee_structure_items i
    INNER JOIN fee_types t
        ON t.id = i.fee_type_id AND t.status = 'ACTIVE'
    INNER JOIN fee_structures f
        ON f.id = i.fee_structure_id AND f.status = 'ACTIVE'
    INNER JOIN school_classes old_class
        ON old_class.id = f.class_id AND old_class.academic_year_id = v_old_year
    INNER JOIN academic_years old_year
        ON old_year.id = old_class.academic_year_id
    INNER JOIN school_classes new_class
        ON new_class.academic_year_id = v_new_year AND new_class.class_name = old_class.class_name
        AND new_class.section_key = old_class.section_key
    INNER JOIN fee_structures new_structure
        ON new_structure.class_id = new_class.id AND new_structure.structure_name = f.structure_name
    WHERE i.status = 'ACTIVE';

    COMMIT;

    SELECT y.year_name, y.year_label, y.status,
           (SELECT COUNT(DISTINCT class_name) FROM school_classes WHERE academic_year_id = y.id) AS classes,
           (SELECT COUNT(*) FROM school_classes WHERE academic_year_id = y.id) AS sections,
           (SELECT COUNT(*) FROM subjects b INNER JOIN school_classes c ON c.id = b.class_id
            WHERE c.academic_year_id = y.id) AS subjects,
           (SELECT COUNT(*) FROM fee_structures f INNER JOIN school_classes c ON c.id = f.class_id
            WHERE c.academic_year_id = y.id) AS fee_structures
    FROM academic_years y
    WHERE y.id = v_new_year;
END ;;
DELIMITER ;
DELIMITER ;;
CREATE PROCEDURE `set_super_admin`(IN p_school_id BIGINT, IN p_user_id BIGINT)
BEGIN
    DECLARE v_role_id BIGINT DEFAULT NULL;
    DECLARE v_moved INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    IF NOT EXISTS (
        SELECT 1 FROM users
        WHERE id = p_user_id AND school_id = p_school_id AND status = 'ACTIVE'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'This is not an active user of this school. Nothing was changed.';
    END IF;

    SELECT MAX(id) INTO v_role_id
    FROM school_roles
    WHERE school_id = p_school_id AND role_name = 'Super Admin';

    IF v_role_id IS NULL THEN

        INSERT INTO school_roles
            (school_id, role_name, status, created_by, created_at, modified_by, updated_at)
        VALUES
            (p_school_id, 'Super Admin', 'ACTIVE', p_user_id, CURRENT_TIMESTAMP(6),
             p_user_id, CURRENT_TIMESTAMP(6));

        SET v_role_id = LAST_INSERT_ID();

        INSERT INTO role_module_mapping
            (role_id, school_module_mapping_id, status, created_by, created_at, updated_at)
        SELECT v_role_id, id, 'ACTIVE', p_user_id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
        FROM school_module_mapping
        WHERE school_id = p_school_id AND status = 'ACTIVE';

    ELSE
        
        UPDATE school_roles
        SET role_name = 'Super Admin', status = 'ACTIVE'
        WHERE id = v_role_id;
    END IF;

    UPDATE user_role_mapping
    SET status = 'INACTIVE', modified_by = p_user_id, updated_at = CURRENT_TIMESTAMP(6)
    WHERE user_id = p_user_id AND status = 'ACTIVE' AND role_id <> v_role_id;

    INSERT INTO user_role_mapping
        (user_id, role_id, status, created_by, created_at, modified_by, updated_at)
    VALUES
        (p_user_id, v_role_id, 'ACTIVE', p_user_id, CURRENT_TIMESTAMP(6),
         p_user_id, CURRENT_TIMESTAMP(6))
    ON DUPLICATE KEY UPDATE
        status = 'ACTIVE', modified_by = p_user_id, updated_at = CURRENT_TIMESTAMP(6);

    
    UPDATE users u
    INNER JOIN user_role_mapping urm
        ON urm.user_id = u.id AND urm.role_id = v_role_id AND urm.status = 'ACTIVE'
    SET u.reporting_manager_id = NULL;

    UPDATE users u
    LEFT JOIN user_role_mapping urm
        ON urm.user_id = u.id AND urm.role_id = v_role_id AND urm.status = 'ACTIVE'
    SET u.reporting_manager_id = p_user_id
    WHERE u.school_id = p_school_id
      AND u.status <> 'DELETED'
      AND u.reporting_manager_id IS NULL
      AND urm.id IS NULL;

    SET v_moved = ROW_COUNT();

    COMMIT;

    SELECT p_school_id AS school_id, p_user_id AS super_admin_user_id,
           v_role_id AS super_admin_role_id, v_moved AS users_given_this_supervisor;
END ;;
DELIMITER ;
DELIMITER ;;
CREATE PROCEDURE `switch_academic_year`(
    IN p_school_id BIGINT, IN p_year_name VARCHAR(50))
BEGIN
    DECLARE v_admin_id BIGINT;
    DECLARE v_new_year BIGINT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SET v_admin_id = (SELECT id FROM users WHERE username = 'root' AND school_id IS NULL);
    SET v_new_year = (SELECT id FROM academic_years
                      WHERE school_id = p_school_id AND year_name = p_year_name
                        AND status = 'UPCOMING' FOR UPDATE);

    IF v_new_year IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'This school has no UPCOMING academic year with this name.';
    END IF;

    
    UPDATE academic_years
    SET status = 'ARCHIVED', modified_by = v_admin_id, updated_at = CURRENT_TIMESTAMP(6)
    WHERE school_id = p_school_id AND status = 'CURRENT';

    UPDATE academic_years
    SET status = 'CURRENT', modified_by = v_admin_id, updated_at = CURRENT_TIMESTAMP(6)
    WHERE id = v_new_year;

    COMMIT;

    SELECT year_name, year_label, start_date, end_date, status
    FROM academic_years
    WHERE school_id = p_school_id
    ORDER BY start_date DESC;
END ;;
DELIMITER ;

SET FOREIGN_KEY_CHECKS = 1;

INSERT INTO modules (id, module_key, module_name, status, description, always_included) VALUES
    (1, 'STUDENT_MGMT', 'Student Management', 'ACTIVE', 'Admissions, profiles and promotion', 0),
    (2, 'HRMS', 'HRMS', 'ACTIVE', 'Staff leave, attendance and holidays', 0),
    (3, 'ATTENDANCE', 'Attendance', 'ACTIVE', 'Daily attendance of students', 0),
    (4, 'FEE_MGMT', 'Fee Management', 'ACTIVE', 'Fee structures, payments and dues', 0),
    (5, 'COMMUNICATION', 'Communication', 'ACTIVE', 'Messages and notices', 0),
    (6, 'LIBRARY', 'Library', 'ACTIVE', 'Books and lending', 0),
    (7, 'EXPENSE_MGMT', 'Expense Management', 'ACTIVE', 'Expenses of the school', 0),
    (8, 'USER_MANAGEMENT', 'User Management', 'ACTIVE', 'Accounts of teachers and staff', 1),
    (9, 'ROLE_MANAGEMENT', 'Roles and Responsibilities', 'ACTIVE', 'What each role can use', 1),
    (10, 'ACADEMIC_MGMT', 'Academic Management', 'ACTIVE', 'Classes, sections and subjects', 0),
    (11, 'TIMETABLE_MGMT', 'Timetable Management', 'ACTIVE', 'Periods and class timetables', 0),
    (12, 'EXAMINATION', 'Examination', 'ACTIVE', 'Exams, marks and report cards', 0);
