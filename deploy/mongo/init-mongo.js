// Khởi tạo người dùng ứng dụng cho MongoDB (notification_db) khi container MongoDB boot lần đầu.
// Mật khẩu lấy từ biến môi trường MONGO_NOTIFICATION_PASSWORD (được truyền qua docker-compose.yml).
const dbName = 'notification_db';
const appUser = 'notification_app';
const appPassword = process.env.MONGO_NOTIFICATION_PASSWORD || 'notification_mongo_dev_pass';

const targetDb = db.getSiblingDB(dbName);

const existing = targetDb.getUser(appUser);
if (!existing) {
  targetDb.createUser({
    user: appUser,
    pwd: appPassword,
    roles: [{ role: 'readWrite', db: dbName }],
  });
  print(`[init-mongo] Created user '${appUser}' with role readWrite on '${dbName}'.`);
} else {
  print(`[init-mongo] User '${appUser}' already exists on '${dbName}', skipping.`);
}

