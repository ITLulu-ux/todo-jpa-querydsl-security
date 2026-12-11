## 실행 방법
1. `src/main/resources/application-example.yaml`을 복사해 `application.yaml`로 저장
2. `jwt.secret.key`에 Base64 인코딩된 32바이트 이상 키 입력
   (PowerShell 생성 예시)
   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
3. 실행
