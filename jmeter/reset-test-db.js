'use strict';
// 重置测试数据库：node jmeter/reset-test-db.js <dbName> <sqlFile>
const fs = require('fs');
const c = require('./lib/common');
const db = process.argv[2];
const sqlFile = process.argv[3];
if (!db || !sqlFile) {
  console.error('Usage: node reset-test-db.js <dbName> <sqlFile>');
  process.exit(1);
}
if (!/^claw_pet_(perf|before|regression)$/.test(db)) {
  console.error('Refusing to reset non-test database: ' + db);
  process.exit(1);
}
const abs = fs.existsSync(sqlFile) ? sqlFile : require('path').resolve(c.WORK_ROOT, sqlFile);
if (!fs.existsSync(abs)) { console.error('SQL file not found: ' + abs); process.exit(1); }
c.mysql('mysql', 'DROP DATABASE IF EXISTS ' + db + '; CREATE DATABASE ' + db + ' CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;');
c.mysql(db, 'source ' + abs.replace(/\\/g, '/'));
const counts = c.mysql(db, "SELECT 'tables', COUNT(*) FROM information_schema.tables WHERE table_schema='" + db + "' UNION ALL SELECT 'users', COUNT(*) FROM users UNION ALL SELECT 'pet_info', COUNT(*) FROM pet_info UNION ALL SELECT 'adopt_application', COUNT(*) FROM adopt_application UNION ALL SELECT 'adopt_record', COUNT(*) FROM adopt_record;");
console.log('RESET_OK ' + db + ' :: ' + counts.map((r) => r.join('=')).join(', '));
