# Requirements 
This files has the purpose of defining requirements for the application

## Performance
- latency for retrieving metadata <= 0.5s ??
- latency for retrieving songs     <= 1.0s 
- energy consuption for mobile app <= ??
    - measurable via energy profiler in android studio
- memory requirements <= ??
    - energy profiler in android studio (test crashed too low RAM)
- time to process nearby users in edge <= ??
- time to switch edge or switch to cloud <= ??


## Features 
_I know features are not numerical requirements but for now we'll keep it like this :)_

### User Perspective

- Search for music
- Listen to music
- Having playlist
- Having a playing queue
- See music of nearby users
- Sharing listening queue with nearby users
- Interact with nearby users listening queue
- Prevent users to interact with listeting queue
- Have a social media structure with friends

#### My proposals 
- A ML preferences engine (like suggestion based on similar profiles or history)
- A Photo based music suggestion (in order to satisfy the usage of a cam)

### System perspective
- Having an admin accout 
- Having some monitoring system (optional)
- Having some testing options
- Moving automatically computation to the cloud whenever edge is not available
