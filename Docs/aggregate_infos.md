# Infos about the exam
## feature requested 
From the form
### Mobile
- [x] GPS: sampled at 1 Hz or 0.2 Hz; no feature uses the position yet
- [x] MEMS sensors: accelerometer, detects motion and sets the GPS rate
- [x] 2D graphics: Compose Canvas, such as the marker on the loudness graph
- [ ] CameraX
- [ ] Notifications (partly: only the media controls that Media3 provides)
- [x] Coroutines/Flow: ViewModels, repositories and sensors
- [x] Use REST API services or similar: Ktor client for our Cloud API
- [x] Other features: background music playback with Media3

### Processing
- [ ] OpenCV or image processing
- [ ] ML Kit
- [ ] on-device LLM or NN model
- [ ] Other libraries

### Databases
- [x] Other: PostgreSQL and Redis in the backend, run locally
- [ ] Local DB (Room, file, etc..) (partly: only settings, in SharedPreferences)
- [ ] External cloud storage (partly: backend code for Google Cloud Storage, no bucket yet)

### Architecture and quality
- [x] MVVM architecture: a ViewModel with StateFlow for the screens
- [x] Unit tests: mobile host tests and backend pytest
- [ ] Other

### Cloud services
- [ ] Firebase (partly: token check in the backend, no project or app sign-in)
- [ ] Autentication (partly: only fixed development accounts work)
- [ ] VM/Container (partly: Docker image runs locally, not deployed)
- [ ] Serverless
- [ ] Autoscaling
- [ ] Load Balancer
- [ ] Database (partly: PostgreSQL runs locally, not in the cloud)
- [ ] Terraform
- [ ] Other

