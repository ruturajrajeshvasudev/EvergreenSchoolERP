-- Dummy data for the LOAD TEST database only. 20 schools, 24,000 students, 1,380 staff.
-- Run through k6/seed/seed.sh, which refuses any database that is not called evergreen_perf.
-- Everything is invented: phone numbers start with 00000 and emails end with example.com.
SET SESSION cte_max_recursion_depth = 100000, foreign_key_checks = 0, sql_log_bin = 0;
SET @now = CURRENT_TIMESTAMP(6), @ys = '2026-06-01', @ye = '2027-05-31', @hash = '__HASH__';
CREATE TABLE seed_n (n INT PRIMARY KEY);
INSERT INTO seed_n WITH RECURSIVE r AS (SELECT 0 n UNION ALL SELECT n+1 FROM r WHERE n < 1999) SELECT n FROM r;
CREATE TABLE seed_name (i INT PRIMARY KEY, boy VARCHAR(20), girl VARCHAR(20), last VARCHAR(20), father VARCHAR(20), mother VARCHAR(20));
INSERT INTO seed_name VALUES
(0,'Aarav','Aarohi','Patil','Sanjay','Sangita'),(1,'Aditya','Aditi','Kadam','Vijay','Vandana'),(2,'Ajinkya','Ankita','Mane','Rajendra','Manisha'),
(3,'Akash','Anushka','Shinde','Suresh','Savita'),(4,'Amey','Apurva','Powar','Mahesh','Jayashree'),(5,'Aniket','Bhakti','Bhosale','Santosh','Smita'),
(6,'Atharva','Chaitrali','Chavan','Ashok','Surekha'),(7,'Chinmay','Gauri','Salokhe','Dattatray','Ujwala'),(8,'Darshan','Isha','Mohite','Balasaheb','Kalpana'),
(9,'Ganesh','Janhavi','Kamble','Shivaji','Archana'),(10,'Harshad','Kavya','Yadav','Nitin','Rekha'),(11,'Imran','Ketaki','Gaikwad','Anil','Farida'),
(12,'Kedar','Mrunal','Khot','Prakash','Sunita');

INSERT INTO schools (id, activation_start_date, activation_end_date, address_line1, board, city, contact_number, contact_person, country, created_at, email, pincode, school_name, school_package, state, status, updated_at)
SELECT n, @ys, @ye, CONCAT(n,' Test Road'), IF(n%2,'CBSE','State Board'), ELT(1+n%4,'Kolhapur','Pune','Sangli','Satara'), CONCAT('+91 00000 ',LPAD(n,5,'0')), 'Test Contact','India',@now,CONCAT('office',n,'@perf.example.com'),'416003',CONCAT('Perf School ',n),'PREMIUM','Maharashtra','ACTIVE',@now
FROM seed_n WHERE n BETWEEN 1 AND 20;
INSERT INTO school_module_mapping (id, module_id, school_id, status) SELECT s.id*100+m.id, m.id, s.id, 'ACTIVE' FROM schools s, modules m;
INSERT INTO school_roles (id, created_at, created_by, role_name, school_id, status, updated_at)
SELECT s.id*10+n, @now, 1, ELT(n,'Super Admin','HR Manager','Accountant','Academic Coordinator','Registrar','Teacher'), s.id, 'ACTIVE', @now FROM schools s, seed_n WHERE n BETWEEN 1 AND 6;
INSERT INTO role_module_mapping (created_at, created_by, role_id, school_module_mapping_id, status, updated_at)
SELECT @now, 1, s.id*10+n, s.id*100+m.id, 'ACTIVE', @now FROM schools s, seed_n, modules m
WHERE n BETWEEN 1 AND 6 AND (n=1 OR FIND_IN_SET(m.module_key, ELT(n,'','HRMS,USER_MANAGEMENT','FEE_MGMT,EXPENSE_MGMT','ACADEMIC_MGMT,STUDENT_MGMT,ATTENDANCE,COMMUNICATION','STUDENT_MGMT,USER_MANAGEMENT,ROLE_MANAGEMENT','STUDENT_MGMT,ATTENDANCE')) > 0);

-- Staff k: 1-2 Super Admin, 3-5 HR, 6-9 accountants, 10-12 coordinators, 13-15 registrars, 16-69 teachers
INSERT INTO users (id, created_at, created_by, email, first_name, last_name, mobile, password_hash, school_id, status, updated_at, username, gender, date_of_birth, address, employee_code, department, employment_type, joining_date, reporting_manager_id, employment_status, designation, staff_type)
SELECT s.id*1000+k.n, @now, 1, CONCAT('s',s.id,'u',k.n,'@perf.example.com'), IF(k.n%2,a.girl,a.boy), b.last, CONCAT('+91 00000 ',LPAD(k.n,5,'0')), @hash, s.id, 'ACTIVE', @now, CONCAT('s',s.id,'u',k.n),
  IF(k.n%2,'FEMALE','MALE'), DATE_ADD('1975-01-01', INTERVAL k.n*170 DAY), CONCAT(k.n,' Demo Colony'), CONCAT('EMP-',k.n), IF(k.n<16,'Administration',ELT(1+k.n%4,'Science','Mathematics','Languages','Social Science')), 'FULL_TIME', '2020-06-10', IF(k.n<3,NULL,s.id*1000+1), 'ACTIVE',
  IF(k.n<3,'Principal',IF(k.n<16,'Office Staff','Teacher')), IF(k.n<16,'NON_TEACHING','TEACHING')
FROM schools s JOIN seed_n k ON k.n BETWEEN 1 AND 69 JOIN seed_name a ON a.i=(k.n*5+s.id)%13 JOIN seed_name b ON b.i=(k.n*3+s.id*2)%13;
INSERT INTO user_role_mapping (user_id, role_id, status, created_by, created_at, updated_at)
SELECT id, school_id*10 + CASE WHEN id%1000<3 THEN 1 WHEN id%1000<6 THEN 2 WHEN id%1000<10 THEN 3 WHEN id%1000<13 THEN 4 WHEN id%1000<16 THEN 5 ELSE 6 END, 'ACTIVE', 1, @now, @now FROM users WHERE school_id IS NOT NULL;

INSERT INTO academic_years (id, school_id, year_name, year_label, start_date, end_date, school_start_time, school_end_time, status, created_by, created_at, updated_at)
SELECT id, id, '2026-2027','2026-27',@ys,@ye,'08:00','13:30','CURRENT',1,@now,@now FROM schools;
INSERT INTO school_classes (id, school_id, academic_year_id, class_name, section_name, room, display_order, section_capacity, class_teacher_id, status, created_by, created_at, updated_at)
SELECT s.id*100+c.n+1, s.id, s.id, CONCAT('Class ',c.n DIV 3+1), ELT(1+c.n%3,'A','B','C'), CONCAT('Room ',101+c.n), c.n DIV 3+1, 50, s.id*1000+16+c.n, 'ACTIVE',1,@now,@now FROM schools s, seed_n c WHERE c.n<30;
INSERT INTO subjects (id, school_id, class_id, subject_name, subject_code, department, teacher_id, status, created_by, created_at, updated_at)
SELECT s.id*1000+c.n*6+b.n+1, s.id, s.id*100+c.n+1, ELT(b.n+1,'Mathematics','Science','English','Marathi','Social Science','Hindi'), ELT(b.n+1,'MAT','SCI','ENG','MAR','SOC','HIN'), 'Academics', s.id*1000+16+(c.n+9*b.n)%54, 'ACTIVE',1,@now,@now
FROM schools s, seed_n c, seed_n b WHERE c.n<30 AND b.n<6;

INSERT INTO students (id, school_id, admission_number, admission_date, first_name, middle_name, last_name, gender, date_of_birth, blood_group, address, status, created_by, created_at, updated_at)
SELECT s.id*10000+k.n, s.id, CONCAT('ADM-',LPAD(k.n,4,'0')), '2026-06-01', IF(k.n%2,a.girl,a.boy), a.father, b.last, IF(k.n%2,'FEMALE','MALE'), DATE_ADD('2010-07-01', INTERVAL (k.n*37)%330+365*(9-(k.n-1) DIV 120) DAY), ELT(1+k.n%4,'O_POSITIVE','A_POSITIVE','B_POSITIVE','AB_POSITIVE'), CONCAT(k.n,' Demo Lane'),'ACTIVE',1,@now,@now
FROM schools s JOIN seed_n k ON k.n BETWEEN 1 AND 1200 JOIN seed_name a ON a.i=(k.n*5+s.id)%13 JOIN seed_name b ON b.i=(k.n DIV 13+s.id)%13;
INSERT INTO student_guardians (student_id, guardian_name, relationship, mobile, email, occupation, is_primary_contact, status, created_by, created_at, updated_at)
SELECT st.id, CONCAT(IF(g.n=0,nm.father,nm.mother),' ',st.last_name), IF(g.n=0,'FATHER','MOTHER'), CONCAT('+91 00000 ',LPAD(st.id%100000,5,'0')), CONCAT('parent',st.id,'@perf.example.com'), 'Farmer', g.n=0,'ACTIVE',1,@now,@now
FROM students st JOIN seed_n g ON g.n<2 JOIN seed_name nm ON nm.i=st.id%13;
INSERT INTO student_academic_mapping (school_id, student_id, academic_year_id, class_id, roll_number, status, created_by, created_at, updated_at)
SELECT school_id, id, school_id, school_id*100+((id%10000)-1) DIV 40+1, ((id%10000)-1)%40+1, 'ACTIVE',1,@now,@now FROM students;

INSERT INTO hrms_settings VALUES (0,'SUNDAY',4,1,@now,NULL,@now);
INSERT INTO hrms_settings SELECT id,'SUNDAY',4,1,@now,NULL,@now FROM schools; DELETE FROM hrms_settings WHERE school_id=0;
CREATE TABLE seed_hol (d DATE, nm VARCHAR(50));
INSERT INTO seed_hol VALUES ('2026-08-15','Independence Day'),('2026-09-14','Ganesh Chaturthi'),('2026-10-02','Gandhi Jayanti'),('2026-10-20','Dussehra'),('2026-11-09','Diwali'),('2026-11-10','Diwali'),('2026-12-25','Christmas'),('2027-01-26','Republic Day');
INSERT INTO holidays (school_id, holiday_date, holiday_name, created_by, created_at) SELECT s.id, h.d, h.nm, 1, @now FROM schools s, seed_hol h;
INSERT INTO school_events (school_id, heading, description, start_date, end_date, created_by, created_at, updated_at)
SELECT s.id, CONCAT(ELT(1+k.n%4,'Sports day ','Parent meeting ','Science fair ','Picnic '),k.n), 'Dummy event', DATE_ADD('2026-07-05', INTERVAL k.n*20 DAY), DATE_ADD('2026-07-05', INTERVAL k.n*20+k.n%2 DAY), 1,@now,@now FROM schools s, seed_n k WHERE k.n<16;
CREATE TABLE seed_day (d DATE PRIMARY KEY);
INSERT INTO seed_day SELECT DATE_ADD('2026-06-15', INTERVAL n DAY) FROM seed_n WHERE DATE_ADD('2026-06-15', INTERVAL n DAY) < CURRENT_DATE AND DAYOFWEEK(DATE_ADD('2026-06-15', INTERVAL n DAY))<>1 AND DATE_ADD('2026-06-15', INTERVAL n DAY) NOT IN (SELECT d FROM seed_hol);
INSERT INTO class_attendance (class_id, attendance_date, created_at, created_by, school_id, student_ids, updated_at)
SELECT c.id, d.d, @now, c.class_teacher_id, c.school_id, x.ids, @now FROM school_classes c JOIN (SELECT class_id, JSON_ARRAYAGG(student_id) ids FROM student_academic_mapping GROUP BY class_id) x ON x.class_id=c.id, seed_day d;
INSERT INTO student_absences (class_id, attendance_date, student_id, created_at, created_by, school_id)
SELECT m.class_id, d.d, m.student_id, @now, 1, m.school_id FROM student_academic_mapping m, seed_day d WHERE CRC32(CONCAT(m.student_id,d.d))%20=0;
INSERT INTO staff_attendance (school_id, user_id, attendance_date, status, created_by, created_at, updated_at)
SELECT u.school_id, u.id, d.d, ELT(1+LEAST(2,CRC32(CONCAT(u.id,d.d))%25),'ABSENT','HALF_DAY','PRESENT'), u.school_id*1000+3, @now, @now FROM users u, seed_day d WHERE u.school_id IS NOT NULL;
INSERT INTO leave_types (id, school_id, type_name, days_per_year, needs_hr_approval, long_leave, paid, status, created_by, created_at, updated_at)
SELECT s.id*10+n, s.id, ELT(n,'Casual leave','Sick leave','Maternity leave'), ELT(n,300,300,180), n=3, n=3, 1,'ACTIVE',1,@now,@now FROM schools s, seed_n WHERE n BETWEEN 1 AND 3;
INSERT INTO leave_requests (school_id, user_id, leave_type_id, start_date, end_date, half_day, days, reason, needs_hr_approval, status, manager_approved_by, decided_by, decided_at, created_by, created_at, updated_at)
SELECT u.school_id, u.id, u.school_id*10+1+k.n%2, d.d, d.d, 0, 1, 'Dummy reason', 0, IF(k.n=3,'REJECTED','APPROVED'), u.school_id*1000+1, u.school_id*1000+1, @now, u.id, @now, @now
FROM users u JOIN seed_n k ON k.n<4 JOIN (SELECT d, ROW_NUMBER() OVER (ORDER BY d) r FROM seed_day) d ON d.r = 5+k.n*30+u.id%25 WHERE u.school_id IS NOT NULL;

INSERT INTO timetable_periods (id, school_id, academic_year_id, period_type, period_name, start_time, end_time, created_by, created_at, updated_at)
SELECT s.id*100+n, s.id, s.id, IF(n IN (3,6),'BREAK','PERIOD'), ELT(n,'Period 1','Period 2','Short break','Period 3','Period 4','Lunch','Period 5','Period 6'), ELT(n,'08:00','08:45','09:30','09:45','10:30','11:15','12:00','12:45'), ELT(n,'08:45','09:30','09:45','10:30','11:15','12:00','12:45','13:30'), 1,@now,@now FROM schools s, seed_n WHERE n BETWEEN 1 AND 8;
INSERT INTO timetable_slots (school_id, class_id, subject_id, day_of_week, period_id, created_by, created_at, updated_at)
SELECT s.id, s.id*100+c.n+1, s.id*1000+c.n*6+(p.n+d.n)%6+1, ELT(d.n+1,'MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY'), s.id*100+ELT(p.n+1,1,2,4,5,7,8), 1,@now,@now
FROM schools s, seed_n c, seed_n d, seed_n p WHERE c.n<30 AND d.n<6 AND p.n<6 AND NOT (d.n=5 AND p.n>2);

INSERT INTO grade_ranges (school_id, academic_year_id, grade_name, min_percentage, created_by, created_at) SELECT s.id, s.id, ELT(n,'A1','A2','B1','B2','C1','C2','D','E'), ELT(n,91,81,71,61,51,41,33,0),1,@now FROM schools s, seed_n WHERE n BETWEEN 1 AND 8;
-- Exam 1 is locked with results. Exam 2 is open, and teachers enter its marks in the test.
INSERT INTO exams (id, school_id, academic_year_id, exam_name, start_date, end_date, status, created_by, created_at, updated_at)
SELECT s.id*10+n, s.id, s.id, ELT(n,'First term exam','Second term exam'), ELT(n,'2026-09-21','2026-12-07'), ELT(n,'2026-09-30','2026-12-16'),'OPEN',1,@now,@now FROM schools s, seed_n WHERE n IN (1,2);
INSERT INTO exam_classes (exam_id, class_id, school_id, status, student_ids, locked_by, locked_at, created_by, created_at)
SELECT e.id, c.id, c.school_id, IF(e.id%10=1,'LOCKED','OPEN'), IF(e.id%10=1,x.ids,NULL), IF(e.id%10=1,c.class_teacher_id,NULL), IF(e.id%10=1,@now,NULL),1,@now
FROM exams e JOIN school_classes c ON c.school_id=e.school_id JOIN (SELECT class_id, JSON_ARRAYAGG(student_id) ids FROM student_academic_mapping GROUP BY class_id) x ON x.class_id=c.id;
INSERT INTO exam_subjects (id, school_id, exam_id, class_id, subject_id, theory_max_marks, theory_passing_marks, created_by, created_at, updated_at)
SELECT e.id*1000+b.id%1000, b.school_id, e.id, b.class_id, b.id, 100, 35, 1,@now,@now FROM exams e JOIN subjects b ON b.school_id=e.school_id;
INSERT INTO exam_marks (exam_subject_id, student_id, school_id, theory_marks, theory_absent, practical_absent, not_applicable, created_by, created_at, updated_at)
SELECT es.id, m.student_id, es.school_id, 30+CRC32(CONCAT(es.id,m.student_id))%70, 0,0,0,1,@now,@now FROM exam_subjects es JOIN student_academic_mapping m ON m.class_id=es.class_id;

INSERT INTO fee_types (id, school_id, fee_name, charge_frequency, status, created_by, created_at, updated_at) SELECT s.id*10+n, s.id, ELT(n,'Tuition fee','Development fee','Exam fee','Transport fee'),'YEARLY','ACTIVE',1,@now,@now FROM schools s, seed_n WHERE n BETWEEN 1 AND 4;
-- Structure 1 is assigned to everybody. Structure 2 (transport) is not, for the bulk test.
INSERT INTO fee_structures (id, school_id, class_id, structure_name, status, created_by, created_at, updated_at) SELECT c.id*10+n, c.school_id, c.id, ELT(n,'Yearly fees','Transport'),'ACTIVE',1,@now,@now FROM school_classes c, seed_n WHERE n IN (1,2);
INSERT INTO fee_structure_items (fee_structure_id, fee_type_id, amount, due_date, status, created_by, created_at, updated_at)
SELECT f.id, f.school_id*10+n, ELT(n,32000,8000,2000,12000), ELT(n,'2026-06-30','2026-07-31','2026-09-30','2026-12-31'),'ACTIVE',1,@now,@now FROM fee_structures f, seed_n WHERE (f.id%10=1 AND n BETWEEN 1 AND 3) OR (f.id%10=2 AND n=4);
INSERT INTO student_fees (id, school_id, student_id, academic_year_id, fee_structure_id, fee_type_id, charge_period, structure_amount, amount, paid_amount, due_date, status, created_by, created_at, updated_at)
SELECT m.student_id*10+n, m.school_id, m.student_id, m.school_id, m.class_id*10+1, m.school_id*10+n, '2026-27', ELT(n,32000,8000,2000), ELT(n,32000,8000,2000), CASE WHEN n>1 AND m.student_id%5<3 THEN ELT(n,0,8000,2000) WHEN n=1 THEN 10000 ELSE 0 END, ELT(n,'2026-06-30','2026-07-31','2026-09-30'),'ACTIVE',1,@now,@now
FROM student_academic_mapping m, seed_n WHERE n BETWEEN 1 AND 3;
INSERT INTO fee_payments (school_id, student_fee_id, academic_year_id, receipt_number, amount, payment_date, payment_mode, created_by, created_at)
SELECT school_id, id, academic_year_id, DENSE_RANK() OVER (PARTITION BY school_id ORDER BY student_id), paid_amount, DATE_ADD('2026-06-15', INTERVAL student_id%150 DAY), ELT(1+student_id%3,'CASH','UPI','CHEQUE'), school_id*1000+6, @now FROM student_fees WHERE paid_amount>0;
INSERT INTO fee_receipt_counters SELECT school_id, MAX(receipt_number) FROM fee_payments GROUP BY school_id;
DROP TABLE seed_n, seed_name, seed_hol, seed_day;
SET SESSION foreign_key_checks = 1;
ANALYZE TABLE users, students, student_academic_mapping, class_attendance, student_absences, staff_attendance, exam_marks, student_fees, fee_payments;
