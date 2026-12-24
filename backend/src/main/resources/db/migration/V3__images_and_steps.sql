-- True when AI read at least one page from a picture, which can misread a word or number
ALTER TABLE document ADD COLUMN read_from_image boolean NOT NULL DEFAULT false;

-- What the model did to find an answer, as shown to the visitor
ALTER TABLE message ADD COLUMN steps jsonb NOT NULL DEFAULT '[]';
