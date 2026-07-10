# VoiceThink API

一个基于Spring Boot的RESTful API服务，提供用户管理等功能。

## 项目特性

- 🚀 基于Spring Boot 3.2.0
- ☕ Java 17
- 📦 Maven构建工具
- 🔧 内置健康检查和监控
- 📝 完整的API文档
- ✅ 数据验证
- 🌐 跨域支持

## 技术栈

- **框架**: Spring Boot 3.2.0
- **Java版本**: 17
- **构建工具**: Maven
- **JSON处理**: Jackson
- **数据验证**: Spring Validation
- **监控**: Spring Boot Actuator

## 快速开始

### 环境要求

- JDK 17+
- Maven 3.6+

### 运行项目

1. 克隆项目到本地
```bash
git clone <repository-url>
cd voicethink-api
```

2. 编译项目
```bash
mvn clean compile
```

3. 运行项目
```bash
mvn spring-boot:run
```

或者打包后运行：
```bash
mvn clean package
java -jar target/voicethink-api-1.0.0.jar
```

4. 访问应用
- 应用地址: http://localhost:8080
- 健康检查: http://localhost:8080/api/health

## API接口

### 健康检查

#### 获取服务状态
```http
GET /api/health
```

#### 心跳检查
```http
GET /api/health/ping
```

### 用户管理

#### 获取所有用户
```http
GET /api/users
```

#### 根据ID获取用户
```http
GET /api/users/{id}
```

#### 创建用户
```http
POST /api/users
Content-Type: application/json

{
  "username": "testuser",
  "email": "test@example.com",
  "name": "测试用户",
  "phone": "13800138000"
}
```

#### 更新用户
```http
PUT /api/users/{id}
Content-Type: application/json

{
  "username": "testuser",
  "email": "test@example.com",
  "name": "测试用户",
  "phone": "13800138000"
}
```

#### 删除用户
```http
DELETE /api/users/{id}
```

## 响应格式

所有API响应都遵循统一的格式：

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {},
  "timestamp": 1640995200000
}
```

- `code`: 状态码
- `message`: 响应消息
- `data`: 响应数据
- `timestamp`: 时间戳

## 项目结构

```
src/
├── main/
│   ├── java/
│   │   └── com/voicethink/api/
│   │       ├── VoiceThinkApiApplication.java  # 主应用程序类
│   │       ├── controller/                    # 控制器层
│   │       │   ├── HealthController.java
│   │       │   └── UserController.java
│   │       ├── model/                         # 数据模型
│   │       │   ├── ApiResponse.java
│   │       │   └── User.java
│   │       └── service/                       # 服务层
│   │           └── UserService.java
│   └── resources/
│       └── application.yml                    # 配置文件
└── test/
    └── java/
        └── com/voicethink/api/                # 测试代码
```

## 配置说明

主要配置项在 `src/main/resources/application.yml` 中：

- 服务端口: 8080
- 日志级别: DEBUG
- JSON格式化: 启用
- 跨域支持: 启用

## 开发指南

### 添加新的API接口

1. 在 `model` 包中创建数据模型
2. 在 `service` 包中创建业务逻辑
3. 在 `controller` 包中创建REST接口
4. 更新API文档

### 代码规范

- 使用Java 17特性
- 遵循Spring Boot最佳实践
- 添加适当的注释和文档
- 使用统一的响应格式

## 许可证

MIT License

## 联系方式

如有问题，请联系开发团队。
