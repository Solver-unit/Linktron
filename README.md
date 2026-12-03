# Linktron


Simple profile comparison of two users on ListenBrainz using java and mysql

# Objective

Have a sample of what tastes, kind and how much someone listen to music and compare with one other user

# Dependencies


- Openjdk21
- Mysql server
- Browser to see html result
- ListenBraiz Account (api key)

# Features


- Terminal based input
- Html page with results (Graphs)
- Easy to add and manage Data Dank

# Disclaimers

- Only tested on my system, so for now i can only assure that it works only on Linux 
- A ListenBrainz account is *REQUIRED* for the api key needed
- As simple as it is there might be bugs and may not be maintained for any time at all

# How to use it?

*Tip:* For easy of use i recommend Eclipse IDE for the java enviroments and compile, and DBeaver for MySQL Server managment

STEP 1 - Open a mysql server in your prefered client

STEP 2 - Setup the enviroments in your prefered IDE, them being:

DB_PASSWORD - The data bank password
DB_URL - The data bank url (EX: jdbc:mysql://localhost:3306/linktron)
DB_USER - The data bank user
LINKTRON_CONTACT - The EMAIL o used to login on ListenBrainz
LISTENBRAINZ_USER_TOKEN - The api key provided to your account

STEP 3 - Run Main.java in your IDE


_After that it should work and greet you with the main console page_


STEP 4 - Use any of the options you want (If it's yor first time running try importing two users using the (1) choice)

STEP 5 - Compare two users using the third option

STEP 6 - A new window page should open in your default broser with the results, if not all generated results are stores in the linktron/reports folder

That's it! You can do this with as many users you'd like (Like a friend group or family members)


# Possible Errors

If at any moment a error appear it may be from this mistakes:

- Closed or unreachble mysql server (Just open or be sure you are within the network of the db)
- Wrong enviroment table (Be sure that Step 2 was done correctly and that the api key is valid)
- https error (No Internet access or ListenBrainz is down)



# Q&A

- Why use only ListenBrainz?
A: Other api would make the project more complex than i can handle, and most other music streaming or store front have a limit or paywall, witch are both out of scope

- Why not Last.fm?
A: Became a subscription only for api usage (lost half the time on this project converting to ListenBrainz because of that...)

- Why use Linktron?
A: This is a open source and open to use simple software made to share and compare the listening expperience of users (Like you and your friends)

- What if i only have a spotify account and want to use Linktron?
A: ListenBrainz has a Spotify importation tool here(https://listenbrainz.org/settings/import/)

# Media

Class Diagram:

![(ClassDiagram)](/Media/ClassDiagram.png)

Relationship Diagram:

![(RelationshipDiagram)](/Media/LinktronRelationshipDiagram.png)

Eclipse:

![(EclipseScreenshot)](/Media/LinktronEclipse.png)

DBeaver:

![(DBeaverScreenshot)](/Media/LinktronDBeaver.png)
