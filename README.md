# OneTimePad

**基于满二叉树的一次一密密钥拆分与还原服务**

![Java](https://img.shields.io/badge/Java-11-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-2.6.5-brightgreen)
![MongoDB](https://img.shields.io/badge/MongoDB-4.0%2B-47A248)
![API](https://img.shields.io/badge/API-REST-blue)
![License](https://img.shields.io/badge/License-MIT-green)

OneTimePad 将一次一密（One-Time Pad）从「两份密钥」扩展为「n 份密钥」：明文在满二叉树上逐层进行 XOR 拆分，最终得到 `2^k` 份等长分额；只有集齐全部分额，才能自底向上还原出原始明文。

---

## 核心特性

- **信息论安全**：所有分额均由 `SecureRandom` 驱动生成，任意单份分额与明文统计独立。
- **n 份协同持有**：密钥组份数支持 2、4、8、16…，可按持有方数量灵活拆分。
- **输入与完整性校验**：非法份数、畸形密钥组、分额长度不一致或内容损坏均以 `400` 明确拒绝，不会静默返回错误明文。
- **开箱即用的 REST 接口**：表单参数直接完成加密与解密，无额外 SDK 依赖。
- **可选记录持久化（默认关闭）**：开启 `onetimepad.persistence.enabled=true` 后，每次加密的明文、密钥组与算法标识写入 MongoDB（`padUnit` 集合）。
- **可选内置前端页面（默认关闭）**：开启 `onetimepad.frontend.enabled=true` 后，同一单体应用通过 `/` 提供 HTML/CSS/JS 加密解密页面；默认不注册前端资源，不暴露任何页面。
- **示例测试**：内置测试演示加密与解密的完整调用链路。

## 工作原理

### 一次一密

对明文 `P` 生成等长随机串 `R`，令两份分额为：

```
A = R
B = P ⊕ R
```

还原时 `P = A ⊕ B`。`R` 为均匀随机且仅使用一次时，单独持有 `A` 或 `B` 无法获得 `P` 的任何信息。

### 满二叉树拆分

设密钥组份数 `G = 2^k`。将明文置于满二叉树根节点，对每个内部节点执行一次上述拆分，叶子层即最终返回的 `G` 份分额：

```text
层 1                    P
                     /     \
层 2              k1           k2         k1 = 随机,  k2 = P ⊕ k1
                 /  \         /  \
层 3           k3    k4     k5    k6      k3 = 随机,  k4 = k1 ⊕ k3
                                          k5 = 随机,  k6 = k2 ⊕ k5
             └──── 密钥组（G = 4）────┘
```

- 加密：自根向下逐层拆分，输出叶子层全部分额。
- 解密：将分额按原顺序置于叶子层，自底向上逐层 XOR 合并，还原根节点。
- 明文封装：加密前明文被封装为 `OTP1` 魔数 + 明文 + SHA-256(明文)（固定增加 36 字节）；解密还原后校验魔数与校验和，不匹配即判定密钥组无效。每份分额长度为明文 UTF-8 字节数 + 36。
- `groupNumber` 必须为 2 的幂且不小于 2（`G = 1` 时输出即为明文本身，不具备保护意义）。

## 快速开始

### 环境要求

| 组件 | 版本 |
| --- | --- |
| JDK | 11（`pom.xml` 编译目标） |
| Maven | 3.6+，或直接使用仓库内置 `./mvnw` |
| MongoDB | 4.0+（可选，仅开启持久化时需要） |

### 启动 MongoDB（可选）

默认配置不会访问 MongoDB；仅当开启 `onetimepad.persistence.enabled=true` 时才需要启动：

```bash
docker run -d --name onetimepad-mongo -p 27017:27017 mongo:5
```

### 构建与运行

```bash
./mvnw clean package
java -jar target/OneTimePad-0.0.1-SNAPSHOT.jar
```

也可在启动时附加参数，同时开启内置前端页面：

```bash
java -jar target/OneTimePad-0.0.1-SNAPSHOT.jar --onetimepad.frontend.enabled=true
```

开发调试可直接以源码模式启动：

```bash
./mvnw spring-boot:run
```

服务默认监听 `8080` 端口。

### 配置项

配置位于 `src/main/resources/application.properties`：

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `onetimepad.persistence.enabled` | `false` | 是否将明文与全部分额写入 MongoDB；默认关闭 |
| `onetimepad.frontend.enabled` | `false` | 是否提供内置 HTML/CSS/JS 前端页面；默认关闭 |
| `spring.data.mongodb.uri` | `mongodb://localhost:27017/database1` | MongoDB 连接串与数据库名（仅开启持久化时生效） |
| `spring.main.lazy-initialization` | `true` | 延迟初始化 Bean；未开启持久化时不会创建 MongoClient，也不连接 MongoDB |
| `server.port` | `8080` | 未显式配置，沿用 Spring Boot 默认值 |

### 内置前端页面（默认关闭）

前端由 `index.html`、`app.css`、`app.js` 三个静态文件组成，随服务端一起打包为单体应用，通过同源 `fetch` 调用 `/api/encryption` 与 `/api/decryption`，不依赖任何外部 CDN。

出于安全默认值考虑，页面资源位于 `src/main/resources/web/`（而非 Spring Boot 自动暴露的 `static/`），且仅在 `onetimepad.frontend.enabled=true` 时由 `FrontendConfig` 注册映射：

```bash
# 方式一：命令行参数
java -jar target/OneTimePad-0.0.1-SNAPSHOT.jar --onetimepad.frontend.enabled=true

# 方式二：修改 src/main/resources/application.properties
# onetimepad.frontend.enabled=true
```

开启后访问 `http://localhost:8080/` 即可使用：

- **加密**：输入明文并选择密钥组份数（2～64），查看并逐份复制十六进制分额，或一键复制完整 `keyGroupText`。
- **解密**：粘贴 `keyGroupText`，还原明文；密钥组不匹配或数据损坏时展示接口返回的错误信息。

未开启时 `/`、`/ui/**` 均返回 `404`，原有 REST 接口行为不变。

## API 参考

- 基础地址：`http://localhost:8080`
- 请求格式：`application/x-www-form-urlencoded`

### 加密

`POST /api/encryption`

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `plainText` | string | 是 | 待加密明文（UTF-8） |
| `groupNumber` | int | 是 | 密钥组份数，须为 2 的幂且 ≥ 2 |

响应体为一条 `PadUnit` 记录：

| 字段 | 说明 |
| --- | --- |
| `encryptionType` | 算法标识，固定为 `一次一密` |
| `plaintext` | 本次加密的明文 |
| `keyGroup` | 原始密钥字节组（Jackson 默认以 Base64 字符串序列化） |
| `keyGroupText` | 密钥组的权威表示：每份密钥的十六进制串组成的 JSON 数组字符串，可直接用于解密 |

持久化由 `onetimepad.persistence.enabled` 控制（默认 `false`）：关闭时接口仅返回本次加密记录，不写入数据库。

```bash
curl -X POST 'http://localhost:8080/api/encryption' \
  --data-urlencode 'plainText=Hello, OneTimePad' \
  --data-urlencode 'groupNumber=4'
```

响应示例（密钥为随机生成的一组示例值，可直接用于下方解密调用）：

```json
{
  "encryptionType": "一次一密",
  "plaintext": "Hello, OneTimePad",
  "keyGroup": [
    "L8CXC/shC70QfR29Rdkqp40447n0AqoZi5s/AnaG9T65CUfPPeaYwGoWg3htkJbmoJPK8Io=",
    "KBbKZcayL8c2JOP20+oysR6Wd92yqqOc6/ZWQ6Q6Er3FikJSB4uCB5pFKEBLSgpn8TEzRAk=",
    "qDZZND1ZpgDPAMmk65ZqmSc192KDtaQ148qnLzJyyRSD8356lrmS0DxyVRA8g9Tj+ClxlHI=",
    "4LRUa0iv7haGdRegE8Am5tn+M2ehxwTpf1bMBMAnfulCZCrdrvyenbKpcafPXjPcRuTXTTc="
  ],
  "keyGroupText": "[\n  \"2fc0970bfb210bbd107d1dbd45d92aa78d38e3b9f402aa198b9b3f027686f53eb90947cf3de698c06a1683786d9096e6a093caf08a\",\n  \"2816ca65c6b22fc73624e3f6d3ea32b11e9677ddb2aaa39cebf65643a43a12bdc58a4252078b82079a4528404b4a0a67f131334409\",\n  \"a83659343d59a600cf00c9a4eb966a992735f76283b5a435e3caa72f3272c91483f37e7a96b992d03c7255103c83d4e3f829719472\",\n  \"e0b4546b48afee16867517a013c026e6d9fe3367a1c704e97f56cc04c0277ee942642addaefc9e9db2a971a7cf5e33dc46e4d74d37\"\n]"
}
```

### 解密

`POST /api/decryption`

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `hexKeyGroupJson` | string | 是 | 与加密响应中 `keyGroupText` 完全一致的 JSON 数组字符串 |

响应体为还原后的明文（`text/plain`）。

解密前会依次校验：JSON 数组格式、份数为不小于 2 的 2 的幂、每项为偶数长度的十六进制字符串、各分额等长；还原后校验信封魔数与 SHA-256 校验和。任一校验失败均返回 `400`，不会返回错误明文。密钥组必须由当前版本加密接口生成，旧格式分额不含校验信息，将被拒绝。

```bash
curl -X POST 'http://localhost:8080/api/decryption' \
  --data-urlencode 'hexKeyGroupJson=["2fc0970bfb210bbd107d1dbd45d92aa78d38e3b9f402aa198b9b3f027686f53eb90947cf3de698c06a1683786d9096e6a093caf08a","2816ca65c6b22fc73624e3f6d3ea32b11e9677ddb2aaa39cebf65643a43a12bdc58a4252078b82079a4528404b4a0a67f131334409","a83659343d59a600cf00c9a4eb966a992735f76283b5a435e3caa72f3272c91483f37e7a96b992d03c7255103c83d4e3f829719472","e0b4546b48afee16867517a013c026e6d9fe3367a1c704e97f56cc04c0277ee942642addaefc9e9db2a971a7cf5e33dc46e4d74d37"]'
```

```text
Hello, OneTimePad
```

> `keyGroupText` 中分额的顺序不可调整；`--data-urlencode` 会自动完成 JSON 的 URL 编码。

### 错误响应

参数或密钥组校验失败时返回 `400 Bad Request`，响应体为 JSON：

```json
{
  "error": "密钥组无效：密钥组不匹配或数据已损坏"
}
```

| 状态码 | 触发条件 |
| --- | --- |
| `400` | `groupNumber` 不是不小于 2 的 2 的幂，或 `plainText` 缺失 |
| `400` | `hexKeyGroupJson` 为空、非法 JSON、非数组、元素不是合法十六进制串、分额长度不一致 |
| `400` | 密钥组份数不是不小于 2 的 2 的幂 |
| `400` | 份数与格式合法，但密钥组不匹配或数据已损坏（完整性校验失败） |

## 安全模型与边界

该方案的安全性依赖以下前提：

1. 随机源为密码学安全的 `SecureRandom`（本项目已满足）；
2. 同一组密钥不重复使用，且分额由不同持有方独立保管。

本仓库的定位是算法演示与接口样例，投入生产前需注意：

- 默认不落库；若开启 `onetimepad.persistence.enabled`，加密接口会将**明文与全部分额**写入 MongoDB，服务端并非零知识；
- 接口未提供身份认证、访问控制与限流，且默认以明文 HTTP 暴露；
- 信封内的 SHA-256 校验和用于发现密钥组错配或数据损坏，不具备对抗恶意伪造的能力：持有全部分额的一方本就可以构造任意明文；
- 生产部署应至少补齐：TLS、鉴权与授权、分额不落库（仅分发给持有方）、密钥生命周期管理与调用审计。

## 项目结构

```text
.
├── pom.xml
├── mvnw / mvnw.cmd                                   # Maven Wrapper
└── src
    ├── main
    │   ├── java/fun/fifu/onetimepad
    │   │   ├── OneTimePadApplication.java            # Spring Boot 启动类
    │   │   ├── collection/FullBinaryTree.java        # 满二叉树：节点索引、层次与父子关系计算
    │   │   ├── config/FrontendConfig.java            # 前端资源映射（仅 frontend.enabled=true 时生效）
    │   │   ├── controller/OneTimePadController.java  # 加解密算法与 REST 接口
    │   │   └── pojo/PadUnit.java                     # 加密记录实体
    │   └── resources
    │       ├── application.properties                # MongoDB 连接与持久化、前端开关配置
    │       └── web/                                  # 内置前端（默认不对外提供）
    │           ├── index.html                        # 加密 / 解密页面结构
    │           ├── app.css                           # 样式（自适应宽屏、窄屏与深色模式）
    │           └── app.js                            # 同源接口调用、复制与交互逻辑
    └── test/java/fun/fifu/onetimepad
        ├── OneTimePadApplicationTests.java           # 二叉树与加解密集成测试
        ├── FrontendConfigTest.java                   # 前端默认关闭的验证
        ├── FrontendEnabledTest.java                  # 开启前端后的页面与接口验证
        └── controller/OneTimePadControllerTest.java  # 参数校验与完整性校验单元测试
```

## 开发与测试

```bash
./mvnw test
```

全部测试均不访问数据库，无需预先启动 MongoDB：`OneTimePadApplicationTests` 通过 Mock `MongoTemplate` 验证 `/api/encryption`、`/api/decryption` 的加密—解密往返及开启持久化时的写入调用；`FrontendConfigTest` 验证前端默认关闭时 `/`、`/ui/**` 返回 `404`；`FrontendEnabledTest` 验证开启 `onetimepad.frontend.enabled=true` 后首页转发、静态资源可取且接口不受影响；`OneTimePadControllerTest` 不依赖 Spring 容器，覆盖默认不落库、篡改分额、混用密钥组、非法份数与畸形输入等校验场景。

## 许可证

本项目基于 [MIT License](LICENSE) 开源。
